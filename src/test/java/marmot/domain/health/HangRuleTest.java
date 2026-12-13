package marmot.domain.health;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class HangRuleTest {

    private static final Instant ANSWERED = Instant.parse("2026-12-08T10:00:00Z");
    private static final HangRule RULE = HangRule.DEFAULT;

    @Test
    void anUnknownServerMayBeProbed() {
        assertThat(RULE.mayProbe(null, ANSWERED)).isTrue();
    }

    @ParameterizedTest
    @CsvSource({"0, false", "59, false", "60, true", "300, true"})
    void anAnsweringServerIsProbedAtMostOncePerMinute(long secondsLater, boolean probe) {
        HangClock clock = HangClock.answeredAt(ANSWERED);

        assertThat(RULE.mayProbe(clock, ANSWERED.plusSeconds(secondsLater))).isEqualTo(probe);
    }

    @Test
    void aSilentServerIsProbedEveryTime() {
        HangClock clock = HangClock.answeredAt(ANSWERED).silent();

        assertThat(RULE.mayProbe(clock, ANSWERED.plusSeconds(1))).isTrue();
    }

    @ParameterizedTest
    @CsvSource({"0, false", "179, false", "180, true", "600, true"})
    void silenceForThreeMinutesIsAHang(long secondsLater, boolean hung) {
        HangClock clock = HangClock.answeredAt(ANSWERED).silent();

        assertThat(RULE.hung(clock, ANSWERED.plusSeconds(secondsLater))).isEqualTo(hung);
    }

    @Test
    void anAnsweringServerNeverHangs() {
        assertThat(RULE.hung(HangClock.answeredAt(ANSWERED), ANSWERED.plus(Duration.ofHours(1))))
                .isFalse();
    }

    @Test
    void silenceCountsFromTheLastAnswerAndStaysThere() {
        HangClock clock = HangClock.answeredAt(ANSWERED).silent().silent();

        assertThat(clock.silentSince()).isEqualTo(ANSWERED);
        assertThat(clock.silentFor(ANSWERED.plusSeconds(90))).isEqualTo(Duration.ofSeconds(90));
    }
}
