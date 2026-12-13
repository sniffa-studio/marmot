package marmot.bootstrap.wiring;

import java.time.Clock;
import java.time.Duration;
import marmot.adapter.minecraft.MinecraftLiveness;
import marmot.application.reconcile.observe.HangProbe;
import marmot.concurrency.KeyedLanes;
import marmot.config.MarmotConfig;
import marmot.files.server.ServerCache;
import marmot.metrics.AgentMetrics;
import marmot.paper.FillApi;
import marmot.paper.PaperJars;
import marmot.reconcile.assembly.Reconciler;

public record ReconcileWiring(Reconciler reconciler, KeyedLanes workers) {
    private static final Duration DRAIN_WAIT = Duration.ofSeconds(10);
    private static final Duration DISCOVER_EVERY = Duration.ofSeconds(60);
    private static final Duration REPORT_REPEAT_EVERY = Duration.ofSeconds(60);

    public static ReconcileWiring create(
            MarmotConfig config, LocalWiring local, DockerWiring docker, FilesWiring files, AgentMetrics metrics) {
        KeyedLanes workers = KeyedLanes.parallel();
        Reconciler reconciler = Reconciler.builder(
                        local.backend(), docker.docker(), files.status(), config.node(), files.directories())
                .knownServers(local.known())
                .rcon(docker.rcon())
                .drainWait(DRAIN_WAIT)
                .serverOps(config.operators())
                .paperJars(new PaperJars(config.paperCacheDir(), new FillApi()))
                .serverCache(new ServerCache(config.serverCacheDir()))
                .hangWatch(new HangProbe(new MinecraftLiveness(docker.rcon()), Clock.systemUTC()))
                .workers(workers)
                .discoverEvery(DISCOVER_EVERY)
                .reportRepeatEvery(REPORT_REPEAT_EVERY)
                .onPrepared(metrics::prepared)
                .build();
        return new ReconcileWiring(reconciler, workers);
    }
}
