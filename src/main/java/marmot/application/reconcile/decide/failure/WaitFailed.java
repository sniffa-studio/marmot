package marmot.application.reconcile.decide.failure;

import marmot.application.reconcile.decide.policy.Decision;
import marmot.domain.retry.RetryVerdict;

public record WaitFailed(RetryVerdict.Wait verdict) implements Decision {}
