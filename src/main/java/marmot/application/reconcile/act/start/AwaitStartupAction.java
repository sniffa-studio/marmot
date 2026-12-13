package marmot.application.reconcile.act.start;

import java.io.IOException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import marmot.application.port.in.ReconcileResult;
import marmot.application.reconcile.act.executor.ActionContext;
import marmot.application.reconcile.act.executor.ActionHandler;
import marmot.application.reconcile.decide.start.AwaitStartup;
import marmot.application.reconcile.observe.Observation;
import marmot.domain.health.StartupWindow;
import marmot.domain.server.DesiredServer;
import marmot.domain.status.RunState;
import marmot.domain.status.ServerStatus;

public final class AwaitStartupAction implements ActionHandler<AwaitStartup> {
    private static final Logger LOGGER = LoggerFactory.getLogger(AwaitStartupAction.class);

    private final ActionContext context;

    public AwaitStartupAction(ActionContext context) {
        this.context = context;
    }

    @Override
    public Class<AwaitStartup> handles() {
        return AwaitStartup.class;
    }

    @Override
    public ReconcileResult handle(AwaitStartup decision, Observation observation)
            throws IOException, InterruptedException {
        DesiredServer server = observation.server();
        ServerStatus starting = context.statuses().get(server.id());
        int waited = starting == null ? 0 : starting.startupTicks();

        if (StartupWindow.DEFAULT.exhausted(waited)) {
            LOGGER.warn(
                    "server {} has been running for {} ticks without accepting connections, reporting it failed",
                    server.id(),
                    waited);
            context.reporter().report(server, RunState.FAILED, context.logs().of(server.containerName()));
            return ReconcileResult.FAILED;
        }
        if (waited == 0) {
            LOGGER.info("server {} is running but not accepting connections yet", server.id());
        } else {
            LOGGER.debug("server {} still not accepting connections after {} ticks", server.id(), waited);
        }
        context.statuses()
                .update(
                        server.id(),
                        new ServerStatus(
                                RunState.RUNNING,
                                starting == null ? 0 : starting.attempts(),
                                starting == null ? null : starting.lastLogs(),
                                waited + 1));
        return ReconcileResult.STARTING;
    }
}
