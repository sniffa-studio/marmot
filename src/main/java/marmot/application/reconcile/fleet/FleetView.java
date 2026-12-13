package marmot.application.reconcile.fleet;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import marmot.domain.container.ContainerSnapshot;
import marmot.domain.server.DesiredServer;

public final class FleetView {
    private volatile List<DesiredServer> known = List.of();
    private volatile List<DesiredServer> running = List.of();
    private volatile Map<String, ContainerSnapshot> snapshots = Map.of();

    public void update(List<DesiredServer> desired, Map<String, ContainerSnapshot> listed) {
        Map<String, ContainerSnapshot> copy = Map.copyOf(listed);
        snapshots = copy;
        known = List.copyOf(desired);
        running = desired.stream()
                .filter(server -> snapshotIn(copy, server).running())
                .filter(server -> !snapshotIn(copy, server).paused())
                .toList();
    }

    public List<DesiredServer> known() {
        return known;
    }

    public List<DesiredServer> running() {
        return running;
    }

    public ContainerSnapshot snapshot(DesiredServer server) {
        return snapshotIn(snapshots, server);
    }

    public Optional<DesiredServer> byContainer(String containerName) {
        return known.stream()
                .filter(server -> server.containerName().equals(containerName))
                .findFirst();
    }

    private static ContainerSnapshot snapshotIn(Map<String, ContainerSnapshot> listed, DesiredServer server) {
        return listed.getOrDefault(server.containerName(), ContainerSnapshot.MISSING);
    }
}
