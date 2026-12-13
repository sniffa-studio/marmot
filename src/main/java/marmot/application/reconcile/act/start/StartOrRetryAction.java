package marmot.application.reconcile.act.start;

import java.io.IOException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import marmot.application.port.in.ReconcileResult;
import marmot.application.reconcile.act.executor.ActionContext;
import marmot.application.reconcile.act.executor.ActionHandler;
import marmot.application.reconcile.decide.start.StartOrRetry;
import marmot.application.reconcile.observe.Observation;
import marmot.application.reconcile.state.Readiness;
import marmot.domain.server.DesiredServer;
import marmot.domain.status.RunState;
import marmot.domain.status.ServerStatus;

public final class StartOrRetryAction implements ActionHandler<StartOrRetry> {
    private static final Logger LOGGER = LoggerFactory.getLogger(StartOrRetryAction.class);

    private final ActionContext context;

    public StartOrRetryAction(ActionContext context) {
        this.context = context;
    }

    @Override
    public Class<StartOrRetry> handles() {
        return StartOrRetry.class;
    }

    @Override
    public ReconcileResult handle(StartOrRetry decision, Observation observation)
            throws IOException, InterruptedException {
        DesiredServer server = observation.server();
        if (decision.resumingRound()) {
            LOGGER.info("server {} was stopped by the node going down, resuming its round", server.containerName());
        }
        if (decision.start().afterPause()) {
            LOGGER.info(
                    "server {} has been failed for {} minutes, trying to start it again",
                    server.id(),
                    context.retry().pause().toMinutes());
        }
        if (context.states().of(server.containerName()).gaveUp()) {
            context.states().update(server.containerName(), state -> state.withGaveUp(false));
        }
        ServerStatus current = context.statuses().get(server.id());
        String lastAttemptLogs = current == null ? null : current.lastLogs();
        if (context.runtime().exists(server.containerName())) {
            lastAttemptLogs = context.logs().of(server.containerName());
            context.runtime().stopAndRemove(server.containerName());
        }

        context.files().prepare(server);
        context.statuses()
                .update(
                        server.id(),
                        new ServerStatus(RunState.RUNNING, decision.start().attempt(), lastAttemptLogs));
        context.hang().forget(server.id());
        context.states().update(server.containerName(), state -> state.withReadiness(Readiness.WAITING));
        context.runtime().run(context.specs().forRun(server));
        return ReconcileResult.STARTED;
    }
}
