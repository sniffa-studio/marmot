package marmot.stats;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import marmot.common.scheduling.Scheduler;
import marmot.backend.ReconnectingStream;
import marmot.adapter.rcon.PlayerCount;
import marmot.application.port.backend.StatsPublisher;
import marmot.application.port.runtime.ContainerRuntime;
import marmot.application.port.runtime.RconConnector;
import marmot.domain.container.ContainerStats;
import marmot.domain.server.DesiredServer;
import marmot.domain.status.ReportedStats;
import marmot.reconcile.assembly.Reconciler;

public final class LiveStats {
    private static final Logger LOGGER = LoggerFactory.getLogger(LiveStats.class);

    private final StatsPublisher backend;
    private final ContainerRuntime docker;
    private final RconConnector rconConnector;
    private final Reconciler reconciler;
    private final String nodeId;
    private final ReconnectingStream stream;

    private final Scheduler worker = Scheduler.named("marmot-live-stats");

    private Scheduler.Task sampling;

    private int intervalSeconds;

    public LiveStats(
            StatsPublisher backend,
            ContainerRuntime docker,
            RconConnector rconConnector,
            Reconciler reconciler,
            String nodeId) {
        this.backend = backend;
        this.docker = docker;
        this.rconConnector = rconConnector;
        this.reconciler = reconciler;
        this.nodeId = nodeId;
        this.stream = new ReconnectingStream("stats interest stream", this::open);
    }

    public void start() {
        stream.start();
    }

    private void open() {
        backend.watchStatsInterest(nodeId, new StatsPublisher.StatsInterestListener() {
            @Override
            public void onInterval(int sampleIntervalSeconds) {
                stream.delivered();
                applyInterval(sampleIntervalSeconds);
            }

            @Override
            public void onClosed(Throwable error) {
                stream.closed(error);
            }
        });
    }

    private synchronized void applyInterval(int seconds) {
        if (seconds == intervalSeconds) {
            return;
        }
        intervalSeconds = seconds;

        if (sampling != null) {
            sampling.cancel();
            sampling = null;
        }

        if (seconds <= 0) {
            LOGGER.info("nobody is watching, live stats off");
            return;
        }
        LOGGER.info("somebody is watching, sampling live stats every {}s", seconds);

        sampling = worker.every(Duration.ofSeconds(seconds), Duration.ZERO, this::sampleQuietly);
    }

    private void sampleQuietly() {
        try {
            sample();
        } catch (Exception e) {
            LOGGER.warn("live stats sample failed, trying again next interval", e);
        }
    }

    private void sample() throws Exception {
        List<DesiredServer> servers = reconciler.lastRunningServers();
        if (servers.isEmpty()) {
            return;
        }

        Map<String, ContainerStats> byContainer =
                docker.stats(servers.stream().map(DesiredServer::containerName).toList());

        List<StatsPublisher.ServerStatsSample> samples = new ArrayList<>();
        for (DesiredServer server : servers) {
            ContainerStats stats = byContainer.get(server.containerName());
            if (stats == null) {
                continue;
            }
            PlayerCount players = PlayerCount.fetch(rconConnector, server);
            samples.add(new StatsPublisher.ServerStatsSample(
                    server.id(),
                    new ReportedStats(
                            stats.cpuPercent(),
                            stats.memoryUsedMb(),
                            stats.memoryLimitMb(),
                            players.online(),
                            players.max())));
        }

        if (!samples.isEmpty()) {
            backend.pushStats(nodeId, samples);
        }
    }
}
