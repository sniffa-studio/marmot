package marmot.domain.health;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class RestartHistoryTest {

    private static final Instant START = Instant.parse("2026-12-08T10:00:00Z");
    private static final Duration WINDOW = Duration.ofMinutes(15);

    @Test
    void theFirstLookCountsNothing() {
        RestartHistory history = RestartHistory.startingAt(7).observe(7, START, WINDOW);

        assertThat(history.recent()).isZero();
    }

    @Test
    void eachNewRestartIsCounted() {
        RestartHistory history =
                RestartHistory.startingAt(0).observe(2, START, WINDOW).observe(3, START.plusSeconds(30), WINDOW);

        assertThat(history.recent()).isEqualTo(3);
        assertThat(history.total()).isEqualTo(3);
    }

    @Test
    void restartsOlderThanTheWindowDropOut() {
        RestartHistory history = RestartHistory.startingAt(0)
                .observe(4, START, WINDOW)
                .observe(5, START.plus(WINDOW).plusSeconds(1), WINDOW);

        assertThat(history.recent()).isEqualTo(1);
    }

    @Test
    void aLowerTotalMeansANewContainerAndStartsOver() {
        RestartHistory history =
                RestartHistory.startingAt(0).observe(4, START, WINDOW).observe(1, START.plusSeconds(10), WINDOW);

        assertThat(history.recent()).isZero();
        assertThat(history.total()).isEqualTo(1);
    }
}
