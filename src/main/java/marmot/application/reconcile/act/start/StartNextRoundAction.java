package marmot.application.reconcile.act.start;

import java.io.IOException;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import marmot.application.port.in.ReconcileResult;
import marmot.application.reconcile.act.executor.ActionContext;
import marmot.application.reconcile.act.executor.ActionHandler;
import marmot.application.reconcile.decide.start.StartNextRound;
import marmot.application.reconcile.observe.Observation;
import marmot.application.reconcile.state.Readiness;
import marmot.domain.container.ContainerSnapshot;
import marmot.domain.round.RoundEnd;
import marmot.domain.server.DesiredServer;
import marmot.domain.status.RunState;
import marmot.domain.status.ServerStatus;

public final class StartNextRoundAction implements ActionHandler<StartNextRound> {
    private static final Logger LOGGER = LoggerFactory.getLogger(StartNextRoundAction.class);

    private final ActionContext context;

    public StartNextRoundAction(ActionContext context) {
        this.context = context;
    }

    @Override
    public Class<StartNextRound> handles() {
        return StartNextRound.class;
    }

    @Override
    public ReconcileResult handle(StartNextRound decision, Observation observation)
            throws IOException, InterruptedException {
        DesiredServer server = observation.server();
        ContainerSnapshot current = context.observer().inspect(server);
        if (!context.rounds()
                .classify(current.stoppedCleanly(), current.finishedAt())
                .equals(Optional.of(RoundEnd.FINISHED))) {
            LOGGER.info(
                    "server {} changed since this tick looked at it, leaving it to the next tick",
                    server.containerName());
            return ReconcileResult.ALREADY_SATISFIED;
        }
        LOGGER.info(
                "server {} finished its round, starting the next one from template {}",
                server.containerName(),
                server.template());

        context.runtime().stopAndRemove(server.containerName());
        context.files().discard(server);

        context.statuses().update(server.id(), new ServerStatus(RunState.RUNNING, 0));
        context.hang().forget(server.id());
        context.files().prepare(server);
        context.states().update(server.containerName(), state -> state.withReadiness(Readiness.WAITING));
        context.runtime().run(context.specs().forRun(server));
        return ReconcileResult.STARTED;
    }
}
