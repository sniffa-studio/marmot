package marmot.application.reconcile.decide.rule;

import java.util.Optional;
import marmot.application.reconcile.decide.policy.Decision;
import marmot.application.reconcile.decide.policy.PolicyRule;
import marmot.application.reconcile.decide.start.StartNextRound;
import marmot.application.reconcile.observe.Observation;
import marmot.application.reconcile.observe.Probes;
import marmot.domain.round.RoundEnd;

public final class RoundEndRule implements PolicyRule {
    @Override
    public Optional<Decision> evaluate(Observation observation, Probes probes) {
        if (probes.roundEnd().equals(Optional.of(RoundEnd.FINISHED))) {
            return Optional.of(new StartNextRound());
        }
        return Optional.empty();
    }
}
