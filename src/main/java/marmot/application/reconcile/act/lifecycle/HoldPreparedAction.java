package marmot.application.reconcile.act.lifecycle;

import java.io.IOException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import marmot.application.port.in.ReconcileResult;
import marmot.application.reconcile.act.executor.ActionContext;
import marmot.application.reconcile.act.executor.ActionHandler;
import marmot.application.reconcile.decide.lifecycle.HoldPrepared;
import marmot.application.reconcile.observe.Observation;
import marmot.application.reconcile.state.Preparation;
import marmot.domain.server.DesiredServer;
import marmot.domain.status.RunState;

public final class HoldPreparedAction implements ActionHandler<HoldPrepared> {
    private static final Logger LOGGER = LoggerFactory.getLogger(HoldPreparedAction.class);

    private final ActionContext context;

    public HoldPreparedAction(ActionContext context) {
        this.context = context;
    }

    @Override
    public Class<HoldPrepared> handles() {
        return HoldPrepared.class;
    }

    @Override
    public ReconcileResult handle(HoldPrepared decision, Observation observation)
            throws IOException, InterruptedException {
        DesiredServer server = observation.server();
        if (!context.states().of(server.containerName()).prepared()) {
            context.files().prepare(server);
            context.states().update(server.containerName(), state -> state.withPreparation(Preparation.PREPARED));
            LOGGER.info("server {} is prepared and waits without running", server.id());
        }
        context.reporter().report(server, RunState.STOPPED);
        return ReconcileResult.PREPARED;
    }
}
