package marmot.domain.retry;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class RetryRuleTest {

    private static final long NOW = 1_000_000_000L;
    private static final long PAUSE = Duration.ofMinutes(15).toMillis();
    private static final RetryRule RULE = RetryRule.DEFAULT;

    @ParameterizedTest
    @CsvSource({"0, 1", "1, 2", "4, 5"})
    void belowFiveAttemptsTheNextOneStarts(int attempts, int next) {
        assertThat(RULE.judge(attempts, 0, NOW)).isEqualTo(new RetryVerdict.Start(next, false));
    }

    @Test
    void theFifthFailureStartsThePauseNow() {
        assertThat(RULE.judge(5, 0, NOW)).isEqualTo(new RetryVerdict.Wait(NOW, true));
    }

    @Test
    void duringThePauseTheFirstFailureTimeIsKept() {
        long failedAt = NOW - PAUSE + 1;

        assertThat(RULE.judge(5, failedAt, NOW)).isEqualTo(new RetryVerdict.Wait(failedAt, false));
    }

    @Test
    void afterThePauseTheCountStartsOver() {
        assertThat(RULE.judge(5, NOW - PAUSE, NOW)).isEqualTo(new RetryVerdict.Start(1, true));
    }
}
