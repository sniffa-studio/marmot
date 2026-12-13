package marmot.application.reconcile.decide.rule;

import java.util.Optional;
import marmot.application.reconcile.decide.failure.WaitFailed;
import marmot.application.reconcile.decide.policy.Decision;
import marmot.application.reconcile.decide.policy.PolicyRule;
import marmot.application.reconcile.decide.start.StartOrRetry;
import marmot.application.reconcile.observe.Observation;
import marmot.application.reconcile.observe.Probes;
import marmot.domain.retry.RetryVerdict;

public final class RetryRule implements PolicyRule {
    @Override
    public Optional<Decision> evaluate(Observation observation, Probes probes) {
        boolean resumingRound = probes.roundEnd().isPresent();
        return Optional.of(
                switch (probes.retry()) {
                    case RetryVerdict.Wait wait -> new WaitFailed(wait);
                    case RetryVerdict.Start start -> new StartOrRetry(start, resumingRound);
                });
    }
}
