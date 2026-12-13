package marmot.application.reconcile.state;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import marmot.domain.status.RunState;

class LastReportTest {
    private static final Duration EVERY = Duration.ofSeconds(60);
    private static final long SECOND = Duration.ofSeconds(1).toNanos();

    @Test
    void theSameReportWithinTheWindowIsARepeat() {
        LastReport last = new LastReport(RunState.RUNNING, null, 0);

        assertThat(last.repeatedBy(RunState.RUNNING, null, 59 * SECOND, EVERY)).isTrue();
    }

    @Test
    void theSameReportAfterTheWindowIsSentAgain() {
        LastReport last = new LastReport(RunState.RUNNING, null, 0);

        assertThat(last.repeatedBy(RunState.RUNNING, null, 60 * SECOND, EVERY)).isFalse();
    }

    @Test
    void aDifferentStateOrDetailIsNeverARepeat() {
        LastReport last = new LastReport(RunState.FAILED, "boom", 0);

        assertThat(last.repeatedBy(RunState.RUNNING, "boom", SECOND, EVERY)).isFalse();
        assertThat(last.repeatedBy(RunState.FAILED, "other", SECOND, EVERY)).isFalse();
    }
}
