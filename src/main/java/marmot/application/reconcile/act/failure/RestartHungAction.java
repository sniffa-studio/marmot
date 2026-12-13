package marmot.application.reconcile.act.failure;

import java.io.IOException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import marmot.application.port.in.ReconcileResult;
import marmot.application.reconcile.act.executor.ActionContext;
import marmot.application.reconcile.act.executor.ActionHandler;
import marmot.application.reconcile.decide.failure.RestartHung;
import marmot.application.reconcile.observe.Observation;
import marmot.domain.server.DesiredServer;
import marmot.domain.status.RunState;
import marmot.domain.status.ServerStatus;

public final class RestartHungAction implements ActionHandler<RestartHung> {
    private static final Logger LOGGER = LoggerFactory.getLogger(RestartHungAction.class);

    private final ActionContext context;

    public RestartHungAction(ActionContext context) {
        this.context = context;
    }

    @Override
    public Class<RestartHung> handles() {
        return RestartHung.class;
    }

    @Override
    public ReconcileResult handle(RestartHung decision, Observation observation)
            throws IOException, InterruptedException {
        DesiredServer server = observation.server();
        long minutes = Math.max(1, context.hang().silentFor(server.id()).toMinutes());
        LOGGER.warn(
                "server {} has not answered for {} minutes although its port is open, restarting it",
                server.id(),
                minutes);

        String logs = context.logs().of(server.containerName());
        context.runtime().stopAndRemove(server.containerName());
        context.hang().forget(server.id());

        ServerStatus current = context.statuses().get(server.id());
        context.statuses()
                .update(
                        server.id(),
                        new ServerStatus(RunState.RUNNING, current == null ? 0 : current.attempts(), logs));
        String reason = "Stopped answering for " + minutes + " minutes, so it was restarted.";
        context.reporter().report(server, RunState.FAILED, logs == null ? reason : reason + "\n" + logs);
        return ReconcileResult.HUNG;
    }
}
