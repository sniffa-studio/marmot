package marmot.local;

import java.io.IOException;
import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import marmot.application.port.backend.Heartbeat;
import marmot.backend.AgentBackendClient;
import marmot.config.MarmotConfig;
import marmot.config.ServerDefinition;
import marmot.config.Servers;
import marmot.domain.command.PendingCommand;
import marmot.domain.server.DesiredServer;
import marmot.domain.status.ReportedStats;
import marmot.domain.status.RunState;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class LocalBackend implements AgentBackendClient {
    private static final Logger LOGGER = LoggerFactory.getLogger(LocalBackend.class);

    static final int STATS_INTERVAL_SECONDS = 15;

    public record CommandOutcome(boolean success, String result, @Nullable ReportedStats stats) {}

    private record Pending(PendingCommand command, CompletableFuture<CommandOutcome> outcome) {}

    private final ConfigSource config;
    private final ServerStore store;
    private final byte[] secret;
    private final Reports reports;
    private final Map<String, Pending> pending = new ConcurrentHashMap<>();
    private final List<ServerChangeListener> changeListeners = new CopyOnWriteArrayList<>();
    private final List<CommandListener> commandListeners = new CopyOnWriteArrayList<>();

    public LocalBackend(ConfigSource config, ServerStore store, byte[] secret, Clock clock) {
        this.config = config;
        this.store = store;
        this.secret = secret.clone();
        this.reports = new Reports(clock);
    }

    public MarmotConfig config() {
        return config.current();
    }

    public void pollConfig() {
        Map<String, Boolean> wantedBefore;
        synchronized (this) {
            wantedBefore = wanted();
            if (!config.reloadIfChanged()) {
                return;
            }
            try {
                store.forgetOverridesExcept(config.current().servers().keySet());
            } catch (IOException e) {
                LOGGER.warn("could not drop overrides of servers no longer in the configuration", e);
            }
            wanted().forEach((name, running) -> {
                Boolean before = wantedBefore.get(name);
                if (before != null && !before.equals(running)) {
                    reports.changed(name);
                }
            });
        }
        changed("*", "configuration file changed");
    }

    private Map<String, Boolean> wanted() {
        Map<String, Boolean> wanted = new LinkedHashMap<>();
        definitions().forEach((name, entry) -> wanted.put(
                name, entry.desired().desiredState() == DesiredServer.DesiredState.RUNNING));
        return wanted;
    }

    public synchronized List<ServerView> servers() {
        List<ServerView> views = new ArrayList<>();
        definitions().forEach((name, entry) -> views.add(view(name, entry)));
        return views;
    }

    public synchronized Optional<ServerView> server(String name) {
        Entry entry = definitions().get(name);
        return entry == null ? Optional.empty() : Optional.of(view(name, entry));
    }

    public ServerView create(String name, ServerDefinition server) throws IOException {
        synchronized (this) {
            Map<String, ServerDefinition> existing = new LinkedHashMap<>();
            definitions().forEach((other, entry) -> existing.put(other, entry.definition()));
            LocalValidation.checkNew(name, server, existing, config.current());
            store.create(name, server);
        }
        LOGGER.info("server {} created through the api", name);
        changed(name, "created");
        return server(name).orElseThrow();
    }

    public ServerView update(String name, ServerStore.Change change) throws IOException {
        synchronized (this) {
            Entry entry = definitions().get(name);
            if (entry == null) {
                throw LocalProblem.notFound(name);
            }
            LocalValidation.checkChange(name, change);
            DesiredServer.DesiredState before = entry.desired().desiredState();
            boolean wasAsleep = entry.definition().asleep();
            store.override(name, change);
            Entry after = definitions().get(name);
            if (after != null
                    && (after.desired().desiredState() != before || after.definition().asleep() != wasAsleep)) {
                reports.changed(name);
            }
        }
        changed(name, "updated");
        return server(name).orElseThrow();
    }

    public void delete(String name) throws IOException {
        synchronized (this) {
            Entry entry = definitions().get(name);
            if (entry == null) {
                throw LocalProblem.notFound(name);
            }
            if (entry.origin() == ServerView.Origin.CONFIG) {
                throw new LocalProblem(
                        LocalProblem.Kind.CONFLICT,
                        name + " is defined in the configuration file, remove it there instead");
            }
            store.remove(name);
        }
        reports.forget(name);
        LOGGER.info("server {} deleted through the api", name);
        changed(name, "deleted");
    }

    public boolean wake(String name) throws IOException {
        ServerView view = server(name).orElseThrow(() -> LocalProblem.notFound(name));
        if (view.desired().desiredState() == DesiredServer.DesiredState.RUNNING) {
            return false;
        }
        update(name, new ServerStore.Change(ServerDefinition.RUNNING, null, null));
        LOGGER.info("server {} woken", name);
        return true;
    }

    public boolean sleep(String name, String reason) throws IOException {
        ServerView view = server(name).orElseThrow(() -> LocalProblem.notFound(name));
        if (view.desired().desiredState() != DesiredServer.DesiredState.RUNNING) {
            return false;
        }
        update(name, new ServerStore.Change(ServerDefinition.ASLEEP, null, null));
        LOGGER.info("server {} put to sleep, {}", name, reason);
        return true;
    }

    public CompletableFuture<CommandOutcome> submit(
            String name, PendingCommand.Type type, String text, Map<String, String> args) {
        if (server(name).isEmpty()) {
            throw LocalProblem.notFound(name);
        }
        PendingCommand command =
                new PendingCommand(UUID.randomUUID().toString(), name, type, text, args);
        CompletableFuture<CommandOutcome> outcome = new CompletableFuture<>();
        pending.put(command.id(), new Pending(command, outcome));
        commandListeners.forEach(listener -> listener.onCommand(command));
        return outcome;
    }

    public @Nullable Heartbeat heartbeat() {
        return reports.heartbeat();
    }

    @Override
    public synchronized List<DesiredServer> discoverServers(String nodeId) {
        List<DesiredServer> desired = new ArrayList<>();
        definitions().forEach((name, entry) -> desired.add(entry.desired()));
        return desired;
    }

    @Override
    public void watchServerChanges(String nodeId, ServerChangeListener listener) {
        changeListeners.add(listener);
    }

    @Override
    public void reportStatus(String serverId, RunState state, @Nullable String message, @Nullable ReportedStats stats) {
        reports.status(serverId, state, message, stats);
    }

    @Override
    public void heartbeat(Heartbeat heartbeat) {
        reports.heartbeat(heartbeat);
    }

    @Override
    public List<PendingCommand> listPendingCommands(String nodeId) {
        return pending.values().stream().map(Pending::command).toList();
    }

    @Override
    public void watchCommands(String nodeId, CommandListener listener) {
        commandListeners.add(listener);
    }

    @Override
    public void completeCommand(String commandId, boolean success, String result, @Nullable ReportedStats stats) {
        Pending done = pending.remove(commandId);
        if (done != null) {
            done.outcome().complete(new CommandOutcome(success, result == null ? "" : result, stats));
        }
    }

    @Override
    public void watchConsoleInterest(String nodeId, ConsoleInterestListener listener) {
        listener.onInterest(Set.of());
    }

    @Override
    public void pushConsole(String nodeId, String serverId, List<String> lines) {}

    @Override
    public void watchStatsInterest(String nodeId, StatsInterestListener listener) {
        listener.onInterval(STATS_INTERVAL_SECONDS);
    }

    @Override
    public void pushStats(String nodeId, List<ServerStatsSample> samples) {
        samples.forEach(sample -> reports.stats(sample.serverId(), sample.stats()));
    }

    private record Entry(ServerView.Origin origin, ServerDefinition definition, DesiredServer desired) {}

    private Map<String, Entry> definitions() {
        MarmotConfig current = config.current();
        Map<String, Entry> entries = new LinkedHashMap<>();
        Map<String, ServerStore.Change> overrides = store.overrides();
        current.servers().forEach((name, server) -> {
            ServerStore.Change change = overrides.get(name);
            ServerDefinition effective = change == null ? server : change.applyTo(server);
            entries.put(name, entry(ServerView.Origin.CONFIG, name, effective, current));
        });
        store.created().forEach((name, server) -> {
            if (entries.containsKey(name)) {
                LOGGER.warn("server {} exists in the configuration file and through the api, the file wins", name);
                return;
            }
            if (server.template() != null && !current.templates().containsKey(server.template())) {
                LOGGER.warn("server {} uses template {}, which is no longer configured, leaving it out",
                        name, server.template());
                return;
            }
            entries.put(name, entry(ServerView.Origin.API, name, server, current));
        });
        return entries;
    }

    private Entry entry(ServerView.Origin origin, String name, ServerDefinition server, MarmotConfig current) {
        return new Entry(origin, server, Servers.toDesired(name, server, current.templates(), secret));
    }

    private ServerView view(String name, Entry entry) {
        Reports.Status status = reports.status(name);
        return new ServerView(
                name,
                entry.origin(),
                entry.definition(),
                entry.desired(),
                status == null ? null : status.state(),
                status == null ? null : status.message(),
                reports.stats(name),
                status == null ? null : status.at(),
                config.current().sleepAfterOf(entry.definition()),
                reports.changedSinceLastReport(name));
    }

    private void changed(String name, String reason) {
        changeListeners.forEach(listener -> listener.onChanged(name, reason));
    }
}
