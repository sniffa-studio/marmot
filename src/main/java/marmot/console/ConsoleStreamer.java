package marmot.console;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import marmot.backend.ReconnectingStream;
import marmot.application.port.backend.ConsolePublisher;
import marmot.domain.server.DesiredServer;
import marmot.reconcile.assembly.Reconciler;

public final class ConsoleStreamer {
    public static final String STARTED_MARKER = "::marmot:started::";

    private static final Logger LOGGER = LoggerFactory.getLogger(ConsoleStreamer.class);

    private final ConsolePublisher backend;
    private final Supplier<List<DesiredServer>> knownServers;
    private final Supplier<List<DesiredServer>> runningServers;
    private final Follower follower;
    private final String nodeId;
    private final ReconnectingStream stream;

    private final Map<String, Follow> following = new HashMap<>();

    private Set<String> wanted = Set.of();

    private boolean stopped;

    public ConsoleStreamer(ConsolePublisher backend, Reconciler reconciler, String nodeId) {
        this(
                backend,
                reconciler::lastKnownServers,
                reconciler::lastRunningServers,
                nodeId,
                ConsoleStreamer::startFollow);
    }

    ConsoleStreamer(
            ConsolePublisher backend,
            Supplier<List<DesiredServer>> knownServers,
            Supplier<List<DesiredServer>> runningServers,
            String nodeId,
            Follower follower) {
        this.backend = backend;
        this.knownServers = knownServers;
        this.runningServers = runningServers;
        this.follower = follower;
        this.nodeId = nodeId;
        this.stream = new ReconnectingStream("console interest stream", this::open);
    }

    public void start() {
        stream.start();
    }

    public void refresh() {
        List<Restarted> restarted;
        synchronized (this) {
            restarted = follow();
        }
        announce(restarted);
    }

    public synchronized void stop() {
        stopped = true;
        following.values().forEach(Follow::stop);
        following.clear();
    }

    private void open() {
        backend.watchConsoleInterest(nodeId, new ConsolePublisher.ConsoleInterestListener() {
            @Override
            public void onInterest(Set<String> serverIds) {
                stream.delivered();
                apply(serverIds);
            }

            @Override
            public void onClosed(Throwable error) {
                stream.closed(error);
            }
        });
    }

    void apply(Set<String> serverIds) {
        List<Restarted> restarted;
        synchronized (this) {
            wanted = Set.copyOf(serverIds);
            restarted = follow();
        }
        announce(restarted);
    }

    private record Restarted(String serverId, CompletableFuture<Void> announced) {}

    private void announce(List<Restarted> restarted) {
        for (Restarted each : restarted) {
            try {
                push(each.serverId(), List.of(STARTED_MARKER));
            } finally {
                each.announced().complete(null);
            }
        }
    }

    private List<Restarted> follow() {
        List<Restarted> restarted = new ArrayList<>();
        if (stopped) {
            return restarted;
        }
        Map<String, String> containerByServerId = new HashMap<>();
        for (DesiredServer server : knownServers.get()) {
            containerByServerId.put(server.id(), server.containerName());
        }
        Set<String> running =
                runningServers.get().stream().map(DesiredServer::id).collect(Collectors.toSet());

        for (String serverId : Set.copyOf(following.keySet())) {
            if (!wanted.contains(serverId)) {
                following.remove(serverId).stop();
                LOGGER.info("nobody is reading the console of server {} any more", serverId);
            }
        }

        for (String serverId : wanted) {
            Follow current = following.get(serverId);
            Instant since = null;
            if (current != null) {
                if (!current.finished() || !running.contains(serverId)) {
                    continue;
                }
                following.remove(serverId);
                since = current.endedAt();
                LOGGER.info("server {} is running again, following its console again", serverId);
            }
            String containerName = containerByServerId.get(serverId);
            if (containerName == null) {
                continue;
            }
            Consumer<List<String>> send = lines -> push(serverId, lines);
            if (since != null) {
                CompletableFuture<Void> announced = new CompletableFuture<>();
                restarted.add(new Restarted(serverId, announced));
                send = lines -> {
                    announced.join();
                    push(serverId, lines);
                };
            }
            following.put(serverId, follower.follow(serverId, containerName, since, send));
        }
        return restarted;
    }

    private void push(String serverId, List<String> lines) {
        try {
            backend.pushConsole(nodeId, serverId, lines);
        } catch (Exception e) {
            LOGGER.warn("could not push {} console line(s) for server {}", lines.size(), serverId, e);
        }
    }

    private static Follow startFollow(
            String serverId, String containerName, Instant since, Consumer<List<String>> send) {
        ConsoleFollow follow = new ConsoleFollow(serverId, containerName, since, send);
        follow.start();
        return follow;
    }

    interface Follow {
        boolean finished();

        Instant endedAt();

        void stop();
    }

    interface Follower {
        Follow follow(String serverId, String containerName, Instant since, Consumer<List<String>> send);
    }
}
