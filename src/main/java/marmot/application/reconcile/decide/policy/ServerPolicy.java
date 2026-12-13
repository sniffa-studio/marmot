package marmot.application.reconcile.decide.policy;

import java.util.List;
import java.util.Optional;
import marmot.application.reconcile.observe.Observation;
import marmot.application.reconcile.observe.Probes;

public final class ServerPolicy {
    private final List<PolicyRule> rules;

    public ServerPolicy(List<PolicyRule> rules) {
        this.rules = List.copyOf(rules);
    }

    public Decision decide(Observation observation, Probes probes) {
        for (PolicyRule rule : rules) {
            Optional<Decision> decision = rule.evaluate(observation, probes);
            if (decision.isPresent()) {
                return decision.get();
            }
        }
        throw new IllegalStateException(
                "no rule decided what to do with server " + observation.server().id());
    }
}
