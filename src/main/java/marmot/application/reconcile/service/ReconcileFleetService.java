package marmot.application.reconcile.service;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import marmot.application.port.in.ReconcileServer;
import marmot.application.port.runtime.ContainerRuntime;
import marmot.application.reconcile.act.support.LatestStats;
import marmot.application.reconcile.fleet.DesiredDiscovery;
import marmot.application.reconcile.fleet.FleetHeartbeat;
import marmot.application.reconcile.fleet.FleetHousekeeping;
import marmot.application.reconcile.fleet.FleetView;
import marmot.application.reconcile.fleet.OrphanReaper;
import marmot.application.reconcile.fleet.RunDirectorySweeper;
import marmot.application.reconcile.observe.Observer;
import marmot.concurrency.KeyedLanes;
import marmot.domain.container.ContainerSnapshot;
import marmot.domain.container.ContainerStats;
import marmot.domain.server.DesiredServer;
import marmot.files.directory.ServerDirectories;

public final class ReconcileFleetService {
    private static final Logger LOGGER = LoggerFactory.getLogger(ReconcileFleetService.class);

    private static final int STATS_EVERY_TICKS = 4;

    public record Housekeepers(
            FleetHeartbeat heartbeat,
            FleetHousekeeping housekeeping,
            OrphanReaper orphans,
            RunDirectorySweeper sweeper) {}

    private final DesiredDiscovery discovery;
    private final ContainerRuntime runtime;
    private final KeyedLanes lanes;
    private final ReconcileServer server;
    private final Observer observer;
    private final FleetView view;
    private final LatestStats stats;
    private final Housekeepers housekeepers;
    private final Duration eventSettle;
    private final List<Runnable> tickListeners = new CopyOnWriteArrayList<>();

    private long ticks;

    public ReconcileFleetService(
            DesiredDiscovery discovery,
            ContainerRuntime runtime,
            KeyedLanes lanes,
            ReconcileServer server,
            Observer observer,
            FleetView view,
            LatestStats stats,
            Housekeepers housekeepers,
            Duration eventSettle) {
        this.discovery = discovery;
        this.runtime = runtime;
        this.lanes = lanes;
        this.server = server;
        this.observer = observer;
        this.view = view;
        this.stats = stats;
        this.housekeepers = housekeepers;
        this.eventSettle = eventSettle;
    }

    public void serversChanged() {
        discovery.markStale();
    }

    public void afterTick(Runnable listener) {
        tickListeners.add(listener);
    }

    public synchronized void tick() {
        Optional<List<DesiredServer>> found = discovery.desired();
        if (found.isEmpty()) {
            return;
        }
        List<DesiredServer> desired = found.get();
        housekeepers.heartbeat().beat(desired.size());

        Map<String, ContainerSnapshot> listed;
        try {
            listed = runtime.inspectAll(
                    desired.stream().map(DesiredServer::containerName).toList());
        } catch (Exception e) {
            LOGGER.warn("could not inspect containers, skipping this tick", e);
            return;
        }

        housekeepers.housekeeping().discovered(view.known(), desired);
        view.update(desired, listed);
        sampleStats();

        for (DesiredServer each : desired) {
            ContainerSnapshot snapshot = view.snapshot(each);
            lanes.submit(each.containerName(), () -> server.reconcile(each, snapshot));
        }

        housekeepers.orphans().reap(desired);
        housekeepers.sweeper().sweep(desired);

        for (Runnable listener : tickListeners) {
            try {
                listener.run();
            } catch (RuntimeException e) {
                LOGGER.warn("a tick listener failed", e);
            }
        }
    }

    public void containerDied(String containerName) {
        Optional<DesiredServer> known = view.byContainer(containerName);
        if (known.isEmpty() || !ServerDirectories.isDynamic(known.get().template())) {
            return;
        }
        DesiredServer died = known.get();
        lanes.request(containerName, () -> {
            try {
                Thread.sleep(eventSettle.toMillis());
                server.reconcile(died, observer.inspect(died));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (Exception e) {
                LOGGER.warn("reconcile after a container event failed for {}", containerName, e);
            }
        });
    }

    public List<DesiredServer> knownServers() {
        return view.known();
    }

    public List<DesiredServer> runningServers() {
        return view.running();
    }

    private void sampleStats() {
        if (ticks++ % STATS_EVERY_TICKS != 0) {
            stats.replace(Map.of());
            return;
        }
        List<String> running =
                view.running().stream().map(DesiredServer::containerName).toList();
        stats.replace(statsOf(running));
    }

    private Map<String, ContainerStats> statsOf(List<String> containerNames) {
        if (containerNames.isEmpty()) {
            return Map.of();
        }
        try {
            return runtime.stats(containerNames);
        } catch (Exception e) {
            LOGGER.warn("could not fetch batched stats for {} running container(s)", containerNames.size(), e);
            return Map.of();
        }
    }
}
