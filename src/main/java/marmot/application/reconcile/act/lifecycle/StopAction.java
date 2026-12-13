package marmot.application.reconcile.act.lifecycle;

import java.io.IOException;
import marmot.application.port.in.ReconcileResult;
import marmot.application.reconcile.act.executor.ActionContext;
import marmot.application.reconcile.act.executor.ActionHandler;
import marmot.application.reconcile.decide.lifecycle.Stop;
import marmot.application.reconcile.observe.Observation;
import marmot.domain.container.ContainerSnapshot;
import marmot.domain.server.DesiredServer;
import marmot.domain.status.RunState;
import marmot.drain.GracefulStop;

public final class StopAction implements ActionHandler<Stop> {
    private final ActionContext context;

    public StopAction(ActionContext context) {
        this.context = context;
    }

    @Override
    public Class<Stop> handles() {
        return Stop.class;
    }

    @Override
    public ReconcileResult handle(Stop decision, Observation observation) throws IOException, InterruptedException {
        DesiredServer server = observation.server();
        ContainerSnapshot container = observation.container();
        boolean running = container.running();
        if (container.paused()) {
            context.runtime().unpause(server.containerName());
        } else if (running) {
            context.gracefulStop().drain(server, GracefulStop.Reason.STOP);
        }
        if (running || container.exists()) {
            context.runtime().stopAndRemove(server.containerName());
        }

        context.files().discard(server);

        context.statuses().remove(server.id());
        context.hang().forget(server.id());
        context.restarts().forget(server.containerName());
        context.reporter().report(server, RunState.STOPPED);
        return ReconcileResult.STOPPED;
    }
}
