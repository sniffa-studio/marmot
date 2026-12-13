package marmot.application.reconcile.observe;

import java.io.IOException;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import marmot.application.port.runtime.ContainerRuntime;
import marmot.application.reconcile.state.ServerStates;
import marmot.domain.container.ContainerSnapshot;
import marmot.domain.server.DesiredServer;

public final class Observer {
    private static final Logger LOGGER = LoggerFactory.getLogger(Observer.class);

    private final ContainerRuntime runtime;
    private final ServerStates states;

    public Observer(ContainerRuntime runtime, ServerStates states) {
        this.runtime = runtime;
        this.states = states;
    }

    public ContainerSnapshot inspect(DesiredServer server) throws IOException, InterruptedException {
        return runtime.inspectAll(List.of(server.containerName()))
                .getOrDefault(server.containerName(), ContainerSnapshot.MISSING);
    }

    public Observation observe(DesiredServer server, ContainerSnapshot listed)
            throws IOException, InterruptedException {
        return new Observation(server, confirmAbsence(server, listed));
    }

    private ContainerSnapshot confirmAbsence(DesiredServer server, ContainerSnapshot snapshot)
            throws IOException, InterruptedException {
        if (snapshot.exists()) {
            markAbsent(server, false);
            return snapshot;
        }
        boolean stopped = server.desiredState() == DesiredServer.DesiredState.STOPPED;
        if (stopped && states.of(server.containerName()).confirmedAbsent()) {
            return snapshot;
        }
        if (!runtime.exists(server.containerName())) {
            markAbsent(server, stopped);
            return snapshot;
        }
        markAbsent(server, false);

        boolean running = runtime.isRunning(server.containerName());
        LOGGER.warn(
                "server {}: `docker inspect` reported no container but `docker ps` still lists it "
                        + "(running={}) - trusting `docker ps`, because acting on the wrong answer would either "
                        + "recreate a live server or report it stopped without stopping it",
                server.id(),
                running);
        return new ContainerSnapshot(true, running, 0, null, -1);
    }

    private void markAbsent(DesiredServer server, boolean absent) {
        if (states.of(server.containerName()).confirmedAbsent() != absent) {
            states.update(server.containerName(), state -> state.withConfirmedAbsent(absent));
        }
    }
}
