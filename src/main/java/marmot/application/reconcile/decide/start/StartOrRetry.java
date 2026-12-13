package marmot.application.reconcile.decide.start;

import marmot.application.reconcile.decide.policy.Decision;
import marmot.domain.retry.RetryVerdict;

public record StartOrRetry(RetryVerdict.Start start, boolean resumingRound) implements Decision {}
