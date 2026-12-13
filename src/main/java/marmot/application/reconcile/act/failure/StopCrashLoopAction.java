package marmot.application.reconcile.act.failure;

import java.io.IOException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import marmot.application.port.in.ReconcileResult;
import marmot.application.reconcile.act.executor.ActionContext;
import marmot.application.reconcile.act.executor.ActionHandler;
import marmot.application.reconcile.decide.failure.StopCrashLoop;
import marmot.application.reconcile.observe.Observation;
import marmot.domain.server.DesiredServer;
import marmot.domain.status.RunState;
import marmot.domain.status.ServerStatus;

public final class StopCrashLoopAction implements ActionHandler<StopCrashLoop> {
    private static final Logger LOGGER = LoggerFactory.getLogger(StopCrashLoopAction.class);

    private final ActionContext context;

    public StopCrashLoopAction(ActionContext context) {
        this.context = context;
    }

    @Override
    public Class<StopCrashLoop> handles() {
        return StopCrashLoop.class;
    }

    @Override
    public ReconcileResult handle(StopCrashLoop decision, Observation observation)
            throws IOException, InterruptedException {
        DesiredServer server = observation.server();
        LOGGER.warn(
                "server {} is crash-looping ({}), stopping and marking FAILED instead of "
                        + "letting Docker restart it forever",
                server.id(),
                decision.detail());

        String crashLogs = context.logs().of(server.containerName());
        context.runtime().stopAndRemove(server.containerName());
        context.restarts().forget(server.containerName());

        context.statuses()
                .update(
                        server.id(),
                        new ServerStatus(RunState.FAILED, context.retry().maxAttempts()));
        context.reporter().report(server, RunState.FAILED, crashLogs);
        return ReconcileResult.CRASH_LOOPING;
    }
}
