package marmot.application.reconcile.fleet;

import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import marmot.application.reconcile.observe.HangProbe;
import marmot.application.reconcile.state.ServerStates;
import marmot.domain.server.DesiredServer;
import marmot.health.RestartWindow;

public final class FleetHousekeeping {
    private final ServerStates states;
    private final HangProbe hang;
    private final RestartWindow restarts;
    private final Consumer<List<DesiredServer>> knownServers;

    public FleetHousekeeping(
            ServerStates states, HangProbe hang, RestartWindow restarts, Consumer<List<DesiredServer>> knownServers) {
        this.states = states;
        this.hang = hang;
        this.restarts = restarts;
        this.knownServers = knownServers;
    }

    public void discovered(List<DesiredServer> previous, List<DesiredServer> desired) {
        forgetVanished(previous, desired);
        knownServers.accept(desired);
    }

    private void forgetVanished(List<DesiredServer> previous, List<DesiredServer> desired) {
        if (desired.isEmpty()) {
            return;
        }
        Set<String> wantedIds = desired.stream().map(DesiredServer::id).collect(Collectors.toSet());
        Set<String> wantedContainers =
                desired.stream().map(DesiredServer::containerName).collect(Collectors.toSet());
        states.retainOnly(wantedContainers);
        for (DesiredServer gone : previous) {
            if (!wantedIds.contains(gone.id())) {
                hang.forget(gone.id());
            }
            if (!wantedContainers.contains(gone.containerName())) {
                restarts.forget(gone.containerName());
            }
        }
    }
}
