package marmot.application.reconcile.act.failure;

import java.io.IOException;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import marmot.application.port.in.ReconcileResult;
import marmot.application.reconcile.act.executor.ActionContext;
import marmot.application.reconcile.act.executor.ActionHandler;
import marmot.application.reconcile.decide.failure.WaitFailed;
import marmot.application.reconcile.observe.Observation;
import marmot.domain.server.DesiredServer;
import marmot.domain.status.RunState;
import marmot.domain.status.ServerStatus;

public final class WaitFailedAction implements ActionHandler<WaitFailed> {
    private static final Logger LOGGER = LoggerFactory.getLogger(WaitFailedAction.class);

    private final ActionContext context;

    public WaitFailedAction(ActionContext context) {
        this.context = context;
    }

    @Override
    public Class<WaitFailed> handles() {
        return WaitFailed.class;
    }

    @Override
    public ReconcileResult handle(WaitFailed decision, Observation observation)
            throws IOException, InterruptedException {
        DesiredServer server = observation.server();
        ServerStatus current = Objects.requireNonNull(context.statuses().get(server.id()));
        if (decision.verdict().firstFailure()) {
            context.statuses()
                    .update(
                            server.id(),
                            new ServerStatus(
                                    current.state(),
                                    current.attempts(),
                                    current.lastLogs(),
                                    current.startupTicks(),
                                    decision.verdict().failedAtMillis()));
        }
        if (!context.states().of(server.containerName()).gaveUp()) {
            context.states().update(server.containerName(), state -> state.withGaveUp(true));
            LOGGER.warn(
                    "max attempts reached for server {}, retrying in {} minutes",
                    server.id(),
                    context.retry().pause().toMinutes());
        }
        context.reporter().report(server, RunState.FAILED, current.lastLogs());
        return ReconcileResult.MAX_ATTEMPTS_REACHED;
    }
}
