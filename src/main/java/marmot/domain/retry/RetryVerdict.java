package marmot.domain.retry;

public sealed interface RetryVerdict {

    record Start(int attempt, boolean afterPause) implements RetryVerdict {}

    record Wait(long failedAtMillis, boolean firstFailure) implements RetryVerdict {}
}
