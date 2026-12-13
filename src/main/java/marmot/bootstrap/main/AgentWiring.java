package marmot.bootstrap.main;

import java.io.IOException;
import java.nio.file.Files;
import java.time.Clock;
import java.time.Duration;
import marmot.adapter.docker.events.DockerEvents;
import marmot.api.ApiServer;
import marmot.bootstrap.lifecycle.Lifecycle;
import marmot.bootstrap.wiring.DockerWiring;
import marmot.bootstrap.wiring.FilesWiring;
import marmot.bootstrap.wiring.LocalWiring;
import marmot.bootstrap.wiring.ObservabilityWiring;
import marmot.bootstrap.wiring.ReconcileWiring;
import marmot.command.CommandPoller;
import marmot.command.CommandStream;
import marmot.common.scheduling.NamedPeriodicTask;
import marmot.config.ApiSettings;
import marmot.config.ConfigException;
import marmot.config.MarmotConfig;
import marmot.console.ConsoleStreamer;
import marmot.local.SleepWatch;
import marmot.metrics.AgentMetrics;
import marmot.reconcile.assembly.Reconciler;
import marmot.reconcile.assembly.ServerChangeStream;
import marmot.stats.LiveStats;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class AgentWiring {

    private static final Logger LOGGER = LoggerFactory.getLogger(AgentWiring.class);

    static final Duration COMMAND_SWEEP_INTERVAL = Duration.ofSeconds(30);
    private static final Duration IMAGE_PRUNE_INTERVAL = Duration.ofHours(24);
    private static final Duration CONFIG_POLL_INTERVAL = Duration.ofSeconds(2);
    private static final Duration SLEEP_CHECK_INTERVAL = Duration.ofSeconds(5);

    private AgentWiring() {}

    public static Lifecycle start(MarmotConfig config, @Nullable String token) throws IOException, InterruptedException {
        ApiSettings api = config.api();
        if (token == null && !api.loopbackOnly()) {
            throw new ConfigException("the api listens on " + api.host()
                    + " but no token is set - set api.token-file or MARMOT_API_TOKEN, or listen on 127.0.0.1");
        }
        FilesWiring files = FilesWiring.create(config);
        LocalWiring local = LocalWiring.create(config);
        DockerWiring docker = DockerWiring.create(config);
        AgentMetrics metrics = new AgentMetrics(AgentMetrics.DEFAULT_FILE);
        ReconcileWiring reconcile = ReconcileWiring.create(config, local, docker, files, metrics);
        ObservabilityWiring.serverGauges(metrics, reconcile);
        Reconciler reconciler = reconcile.reconciler();
        CommandPoller commands = new CommandPoller(
                local.backend(), docker.docker(), docker.rcon(), config.node(), local.known(), reconcile.workers());

        NamedPeriodicTask reconcileTask = NamedPeriodicTask.start(
                "marmot-reconcile",
                Duration.ofSeconds(config.syncIntervalSeconds()),
                metrics.timed(reconciler::tick),
                error -> LOGGER.error("reconcile tick failed, continuing on the next one", error));
        ObservabilityWiring.reconcileGauge(metrics, reconcileTask);
        Lifecycle lifecycle = new Lifecycle();
        if (config.pruneImages()) {
            NamedPeriodicTask pruneTask = NamedPeriodicTask.start(
                    "marmot-image-prune",
                    IMAGE_PRUNE_INTERVAL,
                    docker.docker()::pruneImages,
                    error -> LOGGER.warn("image prune failed", error));
            lifecycle.closeLast("image prune task", pruneTask::close);
        }
        NamedPeriodicTask commandTask = NamedPeriodicTask.start(
                "marmot-commands",
                COMMAND_SWEEP_INTERVAL,
                commands::tick,
                error -> LOGGER.error("command sweep failed, continuing on the next one", error));
        NamedPeriodicTask configTask = NamedPeriodicTask.start(
                "marmot-config",
                CONFIG_POLL_INTERVAL,
                local.backend()::pollConfig,
                error -> LOGGER.warn("checking the configuration file failed", error));

        SleepWatch sleepWatch = new SleepWatch(local.backend(), Clock.systemUTC());
        NamedPeriodicTask sleepTask = NamedPeriodicTask.start(
                "marmot-sleep",
                SLEEP_CHECK_INTERVAL,
                sleepWatch::tick,
                error -> LOGGER.warn("checking for empty servers failed", error));

        new CommandStream(local.backend(), commands, config.node()).start();
        new ServerChangeStream(local.backend(), reconciler, config.node()).start();
        DockerEvents dockerEvents = DockerEvents.fromCli(event -> reconciler.containerDied(event.container()));
        dockerEvents.start();
        new LiveStats(local.backend(), docker.docker(), docker.rcon(), reconciler, config.node()).start();
        ConsoleStreamer consoleStreamer = new ConsoleStreamer(local.backend(), reconciler, config.node());
        reconciler.afterTick(consoleStreamer::refresh);
        consoleStreamer.start();

        ApiServer apiServer = ApiServer.start(local.backend(), metrics::scrape, token, api.host(), api.port());

        return lifecycle
                .closeLast("api", apiServer::close)
                .closeLast("reconcile task", reconcileTask::close)
                .closeLast("command task", commandTask::close)
                .closeLast("config task", configTask::close)
                .closeLast("sleep task", sleepTask::close)
                .closeLast("console follows", consoleStreamer::stop)
                .closeLast("docker events", dockerEvents::stop);
    }

    static @Nullable String token(MarmotConfig config, @Nullable String fromEnv) throws IOException {
        if (fromEnv != null && !fromEnv.isBlank()) {
            return fromEnv.strip();
        }
        if (config.api().tokenFile() == null) {
            return null;
        }
        String fromFile = Files.readString(config.api().tokenFile()).strip();
        if (fromFile.isEmpty()) {
            throw new ConfigException(config.api().tokenFile() + " is empty");
        }
        return fromFile;
    }
}
