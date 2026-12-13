package marmot.application.reconcile.decide.rule;

import java.util.Optional;
import marmot.application.reconcile.decide.lifecycle.Stop;
import marmot.application.reconcile.decide.policy.Decision;
import marmot.application.reconcile.decide.policy.PolicyRule;
import marmot.application.reconcile.observe.Observation;
import marmot.application.reconcile.observe.Probes;
import marmot.domain.server.DesiredServer;

public final class StoppedRule implements PolicyRule {
    @Override
    public Optional<Decision> evaluate(Observation observation, Probes probes) {
        if (observation.server().desiredState() == DesiredServer.DesiredState.STOPPED) {
            return Optional.of(new Stop());
        }
        return Optional.empty();
    }
}
