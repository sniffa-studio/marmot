package marmot.application.reconcile.decide.policy;

import java.util.Optional;
import marmot.application.reconcile.observe.Observation;
import marmot.application.reconcile.observe.Probes;

@FunctionalInterface
public interface PolicyRule {
    Optional<Decision> evaluate(Observation observation, Probes probes);
}
