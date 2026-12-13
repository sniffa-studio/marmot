package marmot.application.reconcile.act.executor;

import java.io.IOException;
import marmot.application.port.in.ReconcileResult;
import marmot.application.reconcile.decide.policy.Decision;
import marmot.application.reconcile.observe.Observation;

public interface ActionHandler<D extends Decision> {
    Class<D> handles();

    ReconcileResult handle(D decision, Observation observation) throws IOException, InterruptedException;
}
