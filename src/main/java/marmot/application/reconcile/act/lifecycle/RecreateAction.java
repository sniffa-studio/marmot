package marmot.application.reconcile.act.lifecycle;

import java.io.IOException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import marmot.application.port.in.ReconcileResult;
import marmot.application.reconcile.act.executor.ActionContext;
import marmot.application.reconcile.act.executor.ActionHandler;
import marmot.application.reconcile.decide.lifecycle.Recreate;
import marmot.application.reconcile.observe.Observation;
import marmot.domain.server.DesiredServer;
import marmot.domain.status.RunState;
import marmot.domain.status.ServerStatus;
import marmot.drain.GracefulStop;

public final class RecreateAction implements ActionHandler<Recreate> {
    private static final Logger LOGGER = LoggerFactory.getLogger(RecreateAction.class);

    private final ActionContext context;

    public RecreateAction(ActionContext context) {
        this.context = context;
    }

    @Override
    public Class<Recreate> handles() {
        return Recreate.class;
    }

    @Override
    public ReconcileResult handle(Recreate decision, Observation observation) throws IOException, InterruptedException {
        DesiredServer server = observation.server();
        LOGGER.info("server {} no longer matches its configuration, recreating it", server.id());

        try {
            context.runtime().ensureImage(server.image());
        } catch (IOException e) {
            LOGGER.error(
                    "server {} wants image {} which cannot be obtained - leaving the "
                            + "running container alone rather than removing it for a "
                            + "replacement that cannot be built",
                    server.id(),
                    server.image(),
                    e);
            context.reporter().report(server, RunState.FAILED, "cannot obtain image " + server.image());
            return ReconcileResult.FAILED;
        }

        context.gracefulStop().stop(server, GracefulStop.Reason.UPDATE);

        context.statuses().update(server.id(), new ServerStatus(RunState.STOPPED, 0));
        context.reporter().report(server, RunState.STOPPED);
        return ReconcileResult.RECONFIGURED;
    }
}
