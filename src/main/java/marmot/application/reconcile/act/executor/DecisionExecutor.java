package marmot.application.reconcile.act.executor;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import marmot.application.port.in.ReconcileResult;
import marmot.application.reconcile.decide.policy.Decision;
import marmot.application.reconcile.observe.Observation;

public final class DecisionExecutor {
    private final Map<Class<? extends Decision>, ActionHandler<?>> handlers;

    public DecisionExecutor(List<ActionHandler<?>> handlers) {
        Map<Class<? extends Decision>, ActionHandler<?>> byDecision = new HashMap<>();
        for (ActionHandler<?> handler : handlers) {
            if (byDecision.put(handler.handles(), handler) != null) {
                throw new IllegalArgumentException(
                        "two handlers for " + handler.handles().getSimpleName());
            }
        }
        this.handlers = Map.copyOf(byDecision);
    }

    public boolean handles(Class<? extends Decision> decision) {
        return handlers.containsKey(decision);
    }

    public ReconcileResult execute(Decision decision, Observation observation)
            throws IOException, InterruptedException {
        ActionHandler<?> handler = handlers.get(decision.getClass());
        if (handler == null) {
            throw new IllegalStateException(
                    "no handler for " + decision.getClass().getSimpleName());
        }
        return run(handler, decision, observation);
    }

    private static <D extends Decision> ReconcileResult run(
            ActionHandler<D> handler, Decision decision, Observation observation)
            throws IOException, InterruptedException {
        return handler.handle(handler.handles().cast(decision), observation);
    }
}
