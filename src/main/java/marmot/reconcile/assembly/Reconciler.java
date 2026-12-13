package marmot.reconcile.assembly;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import marmot.adapter.host.BootTime;
import marmot.adapter.minecraft.PortReadiness;
import marmot.adapter.rcon.DefaultRconConnector;
import marmot.application.port.in.ReconcileResult;
import marmot.application.port.in.ReconcileServer;
import marmot.application.port.runtime.ContainerRuntime;
import marmot.application.port.runtime.PortCheck;
import marmot.application.port.runtime.RconConnector;
import marmot.application.port.storage.ServerFiles;
import marmot.application.port.storage.StatusRepository;
import marmot.application.reconcile.act.executor.ActionContext;
import marmot.application.reconcile.act.support.CrashLogs;
import marmot.application.reconcile.act.support.LatestStats;
import marmot.application.reconcile.act.support.StatusReporter;
import marmot.application.reconcile.decide.rule.StandardPolicy;
import marmot.application.reconcile.fleet.DesiredDiscovery;
import marmot.application.reconcile.fleet.FleetHousekeeping;
import marmot.application.reconcile.fleet.FleetView;
import marmot.application.reconcile.fleet.OrphanReaper;
import marmot.application.reconcile.fleet.RunDirectorySweeper;
import marmot.application.reconcile.observe.DriftDetector;
import marmot.application.reconcile.observe.HangProbe;
import marmot.application.reconcile.observe.LiveProbes;
import marmot.application.reconcile.observe.Observer;
import marmot.application.reconcile.observe.ReadinessProbe;
import marmot.application.reconcile.service.ReconcileFleetService;
import marmot.application.reconcile.service.ReconcileServerService;
import marmot.application.reconcile.service.StandardActions;
import marmot.application.reconcile.state.ServerStates;
import marmot.backend.AgentBackendClient;
import marmot.backend.KnownServers;
import marmot.concurrency.KeyedLanes;
import marmot.config.ServerOperator;
import marmot.domain.container.ContainerSnapshot;
import marmot.domain.retry.RetryRule;
import marmot.domain.round.RoundEndClassifier;
import marmot.domain.server.DesiredServer;
import marmot.drain.GracefulStop;
import marmot.files.directory.ServerDirectories;
import marmot.files.server.ServerCache;
import marmot.health.RestartWindow;
import marmot.paper.PaperJars;
import marmot.reconcile.hook.ProxyForwardingHook;
import marmot.reconcile.hook.RoundOpsHook;
import marmot.reconcile.hook.ServerCacheHook;
import marmot.reconcile.hook.ServerHook;

public final class Reconciler {
    private static final Duration DEFAULT_DRAIN_WAIT = Duration.ofSeconds(10);

    private final ServerStates states = new ServerStates();

    private final Observer observer;

    private final ReconcileServer service;

    private final ReconcileFleetService fleet;

    private Reconciler(Builder builder) {
        ContainerSpecs specs = new ContainerSpecs(builder.directories, builder.paperJars);
        KnownServers knownServers =
                builder.knownServers == null ? new KnownServers(builder.backend, builder.nodeId) : builder.knownServers;
        Predicate<IOException> absorbed = e -> false;
        this.observer = new Observer(builder.docker, states);
        FleetView view = new FleetView();
        LatestStats stats = new LatestStats();

        List<ServerHook> hooks = new ArrayList<>(List.of(
                new ProxyForwardingHook(builder.directories),
                new RoundOpsHook(builder.serverOps, builder.directories)));
        if (builder.serverCache != null) {
            hooks.add(new ServerCacheHook(
                    builder.serverCache,
                    builder.directories,
                    server -> specs.forRun(server).paperJar()));
        }
        ServerFiles files = new DirectoryServerFiles(builder.directories, hooks, view::known, builder.onPrepared);
        RoundEndClassifier rounds = new RoundEndClassifier(builder.bootedAt);
        StatusReporter reporter = new StatusReporter(builder.backend, states, builder.reportRepeatEvery, absorbed);
        LiveProbes probes = new LiveProbes(
                new ReadinessProbe(builder.readiness, states),
                builder.hangWatch,
                new DriftDetector(specs::fingerprint, states),
                builder.restarts,
                rounds,
                builder.statusStore,
                RetryRule.DEFAULT,
                builder.clock);
        ActionContext context = new ActionContext(
                builder.docker,
                builder.statusStore,
                reporter,
                files,
                specs,
                new GracefulStop(builder.docker, builder.rconConnector, builder.drainWait),
                builder.hangWatch,
                builder.restarts,
                states,
                stats,
                new CrashLogs(builder.docker),
                observer,
                rounds,
                RetryRule.DEFAULT);
        this.service = new ReconcileServerService(
                observer, probes, StandardPolicy.create(), StandardActions.create(context), states, reporter);
        this.fleet = new ReconcileFleetService(
                new DesiredDiscovery(builder.backend, builder.nodeId, builder.discoverEvery, absorbed),
                builder.docker,
                builder.workers,
                service,
                observer,
                view,
                stats,
                new ReconcileFleetService.Housekeepers(
                        new NodeHeartbeat(builder.backend, builder.nodeId, builder.directories),
                        new FleetHousekeeping(states, builder.hangWatch, builder.restarts, knownServers::update),
                        new OrphanReaper(builder.docker, builder.workers),
                        new RunDirectorySweeper(builder.docker, files)),
                builder.eventSettle);
    }

    public static Builder builder(
            AgentBackendClient backend,
            ContainerRuntime docker,
            StatusRepository statusStore,
            String nodeId,
            ServerDirectories directories) {
        return new Builder(backend, docker, statusStore, nodeId, directories);
    }

    public static final class Builder {
        private final AgentBackendClient backend;
        private final ContainerRuntime docker;
        private final StatusRepository statusStore;
        private final String nodeId;
        private RconConnector rconConnector = new DefaultRconConnector(Duration.ofSeconds(5));
        private Duration drainWait = DEFAULT_DRAIN_WAIT;
        private PortCheck readiness = PortReadiness.REAL;
        private final ServerDirectories directories;
        private List<ServerOperator> serverOps = List.of();
        private Function<String, Optional<Path>> paperJars = version -> Optional.empty();
        private HangProbe hangWatch = HangProbe.OFF;
        private RestartWindow restarts = new RestartWindow(Clock.systemUTC());
        private Instant bootedAt = BootTime.read();
        private ServerCache serverCache;
        private KnownServers knownServers;
        private KeyedLanes workers = KeyedLanes.inline();
        private Clock clock = Clock.systemUTC();
        private Duration eventSettle = Duration.ofSeconds(2);
        private Duration discoverEvery = Duration.ZERO;
        private Duration reportRepeatEvery = Duration.ZERO;
        private Consumer<Duration> onPrepared = took -> {};

        private Builder(
                AgentBackendClient backend,
                ContainerRuntime docker,
                StatusRepository statusStore,
                String nodeId,
                ServerDirectories directories) {
            this.backend = backend;
            this.docker = docker;
            this.statusStore = statusStore;
            this.nodeId = nodeId;
            this.directories = Objects.requireNonNull(directories, "directories");
        }

        public Builder rcon(RconConnector rconConnector) {
            this.rconConnector = rconConnector;
            return this;
        }

        public Builder drainWait(Duration drainWait) {
            this.drainWait = drainWait;
            return this;
        }

        public Builder readiness(PortCheck readiness) {
            this.readiness = readiness;
            return this;
        }

        public Builder serverOps(List<ServerOperator> serverOps) {
            this.serverOps = serverOps;
            return this;
        }

        public Builder paperJars(PaperJars jars) {
            this.paperJars = jars::jarFor;
            return this;
        }

        public Builder serverCache(ServerCache serverCache) {
            this.serverCache = serverCache;
            return this;
        }

        public Builder hangWatch(HangProbe hangWatch) {
            this.hangWatch = hangWatch;
            return this;
        }

        public Builder restartWindow(RestartWindow restarts) {
            this.restarts = restarts;
            return this;
        }

        public Builder bootedAt(Instant bootedAt) {
            this.bootedAt = bootedAt;
            return this;
        }

        public Builder knownServers(KnownServers knownServers) {
            this.knownServers = knownServers;
            return this;
        }

        public Builder workers(KeyedLanes workers) {
            this.workers = workers;
            return this;
        }

        public Builder eventSettle(Duration eventSettle) {
            this.eventSettle = eventSettle;
            return this;
        }

        public Builder discoverEvery(Duration discoverEvery) {
            this.discoverEvery = discoverEvery;
            return this;
        }

        public Builder clock(Clock clock) {
            this.clock = clock;
            return this;
        }

        public Builder reportRepeatEvery(Duration reportRepeatEvery) {
            this.reportRepeatEvery = reportRepeatEvery;
            return this;
        }

        public Builder onPrepared(Consumer<Duration> onPrepared) {
            this.onPrepared = onPrepared;
            return this;
        }

        public Reconciler build() {
            return new Reconciler(this);
        }
    }

    public void serversChanged() {
        fleet.serversChanged();
    }

    public void tick() {
        fleet.tick();
    }

    public void afterTick(Runnable listener) {
        fleet.afterTick(listener);
    }

    public void containerDied(String containerName) {
        fleet.containerDied(containerName);
    }

    public List<DesiredServer> lastRunningServers() {
        return fleet.runningServers();
    }

    public List<DesiredServer> lastKnownServers() {
        return fleet.knownServers();
    }

    ServerStates states() {
        return states;
    }

    ReconcileResult reconcileOne(DesiredServer server) throws IOException, InterruptedException {
        return reconcileOne(server, observer.inspect(server));
    }

    ReconcileResult reconcileOne(DesiredServer server, ContainerSnapshot snapshot) {
        return service.reconcile(server, snapshot);
    }
}
