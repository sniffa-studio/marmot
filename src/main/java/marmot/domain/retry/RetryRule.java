package marmot.domain.retry;

import java.time.Duration;

public record RetryRule(int maxAttempts, Duration pause) {

    public static final RetryRule DEFAULT = new RetryRule(5, Duration.ofMinutes(15));

    public RetryVerdict judge(int attempts, long failedAtMillis, long nowMillis) {
        if (attempts < maxAttempts) {
            return new RetryVerdict.Start(attempts + 1, false);
        }
        long since = failedAtMillis == 0 ? nowMillis : failedAtMillis;
        if (nowMillis - since < pause.toMillis()) {
            return new RetryVerdict.Wait(since, failedAtMillis == 0);
        }
        return new RetryVerdict.Start(1, true);
    }
}
