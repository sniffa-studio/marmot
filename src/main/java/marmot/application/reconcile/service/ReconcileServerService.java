package marmot.application.reconcile.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import marmot.application.port.in.ReconcileResult;
import marmot.application.port.in.ReconcileServer;
import marmot.application.reconcile.act.executor.DecisionExecutor;
import marmot.application.reconcile.act.support.StatusReporter;
import marmot.application.reconcile.decide.lifecycle.HoldPrepared;
import marmot.application.reconcile.decide.policy.Decision;
import marmot.application.reconcile.decide.policy.ServerPolicy;
import marmot.application.reconcile.observe.LiveProbes;
import marmot.application.reconcile.observe.Observation;
import marmot.application.reconcile.observe.Observer;
import marmot.application.reconcile.state.Preparation;
import marmot.application.reconcile.state.ServerStates;
import marmot.domain.container.ContainerSnapshot;
import marmot.domain.server.DesiredServer;
import marmot.domain.status.RunState;

public final class ReconcileServerService implements ReconcileServer {
    private static final Logger LOGGER = LoggerFactory.getLogger(ReconcileServerService.class);

    private final Observer observer;
    private final LiveProbes probes;
    private final ServerPolicy policy;
    private final DecisionExecutor executor;
    private final ServerStates states;
    private final StatusReporter reporter;

    public ReconcileServerService(
            Observer observer,
            LiveProbes probes,
            ServerPolicy policy,
            DecisionExecutor executor,
            ServerStates states,
            StatusReporter reporter) {
        this.observer = observer;
        this.probes = probes;
        this.policy = policy;
        this.executor = executor;
        this.states = states;
        this.reporter = reporter;
    }

    @Override
    public ReconcileResult reconcile(DesiredServer server, ContainerSnapshot listed) {
        try {
            Observation observation = observer.observe(server, listed);
            Decision decision = policy.decide(observation, probes.of(observation));
            if (!(decision instanceof HoldPrepared)) {
                states.update(server.containerName(), state -> state.withPreparation(Preparation.NONE));
            }
            return executor.execute(decision, observation);
        } catch (Exception e) {
            LOGGER.warn("reconcile failed for server {}", server.id(), e);
            reporter.report(server, RunState.FAILED, e.getMessage());
            return ReconcileResult.FAILED;
        }
    }
}
