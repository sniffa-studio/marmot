package marmot.application.reconcile.observe;

import java.util.Optional;
import marmot.domain.retry.RetryVerdict;
import marmot.domain.round.RoundEnd;

public interface Probes {
    Optional<String> crashLoop();

    boolean drifted();

    boolean answered();

    boolean hung();

    Optional<RoundEnd> roundEnd();

    RetryVerdict retry();
}
