package marmot.application.reconcile.act.lifecycle;

import java.io.IOException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import marmot.application.port.in.ReconcileResult;
import marmot.application.reconcile.act.executor.ActionContext;
import marmot.application.reconcile.act.executor.ActionHandler;
import marmot.application.reconcile.decide.lifecycle.HoldSpare;
import marmot.application.reconcile.observe.Observation;
import marmot.domain.server.DesiredServer;
import marmot.domain.status.RunState;
import marmot.domain.status.ServerStatus;

public final class HoldSpareAction implements ActionHandler<HoldSpare> {
    private static final Logger LOGGER = LoggerFactory.getLogger(HoldSpareAction.class);

    private final ActionContext context;

    public HoldSpareAction(ActionContext context) {
        this.context = context;
    }

    @Override
    public Class<HoldSpare> handles() {
        return HoldSpare.class;
    }

    @Override
    public ReconcileResult handle(HoldSpare decision, Observation observation)
            throws IOException, InterruptedException {
        DesiredServer server = observation.server();
        if (!observation.container().paused()) {
            context.runtime().pause(server.containerName());
            context.hang().forget(server.id());
            LOGGER.info("server {} is ready and now waits frozen as a spare", server.id());
        }
        context.statuses().update(server.id(), new ServerStatus(RunState.RUNNING, 0));
        context.reporter()
                .report(server, RunState.RUNNING, null, context.stats().reportedFor(server.containerName()));
        return ReconcileResult.STANDBY;
    }
}
