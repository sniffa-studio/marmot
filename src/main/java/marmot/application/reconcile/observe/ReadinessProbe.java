package marmot.application.reconcile.observe;

import marmot.application.port.runtime.PortCheck;
import marmot.application.reconcile.state.Readiness;
import marmot.application.reconcile.state.ServerStates;
import marmot.domain.server.DesiredServer;

public final class ReadinessProbe {
    private final PortCheck ports;
    private final ServerStates states;

    public ReadinessProbe(PortCheck ports, ServerStates states) {
        this.ports = ports;
        this.states = states;
    }

    public boolean answered(DesiredServer server) {
        if (states.of(server.containerName()).answered()) {
            return true;
        }
        if (!ports.accepts(server)) {
            return false;
        }
        states.update(server.containerName(), state -> state.withReadiness(Readiness.ANSWERED));
        return true;
    }
}
