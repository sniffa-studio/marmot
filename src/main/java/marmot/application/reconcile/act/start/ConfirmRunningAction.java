package marmot.application.reconcile.act.start;

import java.io.IOException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import marmot.application.port.in.ReconcileResult;
import marmot.application.reconcile.act.executor.ActionContext;
import marmot.application.reconcile.act.executor.ActionHandler;
import marmot.application.reconcile.decide.start.ConfirmRunning;
import marmot.application.reconcile.observe.Observation;
import marmot.domain.server.DesiredServer;
import marmot.domain.status.RunState;
import marmot.domain.status.ServerStatus;

public final class ConfirmRunningAction implements ActionHandler<ConfirmRunning> {
    private static final Logger LOGGER = LoggerFactory.getLogger(ConfirmRunningAction.class);

    private final ActionContext context;

    public ConfirmRunningAction(ActionContext context) {
        this.context = context;
    }

    @Override
    public Class<ConfirmRunning> handles() {
        return ConfirmRunning.class;
    }

    @Override
    public ReconcileResult handle(ConfirmRunning decision, Observation observation)
            throws IOException, InterruptedException {
        DesiredServer server = observation.server();
        if (decision.thaw()) {
            context.runtime().unpause(server.containerName());
            context.hang().forget(server.id());
            LOGGER.info("server {} was a frozen spare and is thawed for players now", server.id());
        }
        context.files().whileRunning(server);
        context.statuses().update(server.id(), new ServerStatus(RunState.RUNNING, 0));
        context.reporter()
                .report(server, RunState.RUNNING, null, context.stats().reportedFor(server.containerName()));
        return ReconcileResult.ALREADY_SATISFIED;
    }
}
