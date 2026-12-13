package marmot.velocity;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class HoldTest {
    private final Instant start = Instant.parse("2026-12-13T12:00:00Z");
    private final Hold hold = new Hold(UUID.randomUUID(), "game-1", start, Duration.ofSeconds(60));

    @Test
    void waitsCountsDownConnectsAndGivesUp() {
        assertThat(hold.step(start.plusSeconds(10), false)).isEqualTo(Hold.Step.WAIT);
        assertThat(hold.secondsLeft(start.plusSeconds(10))).isEqualTo(50);
        assertThat(hold.step(start.plusSeconds(30), true)).isEqualTo(Hold.Step.CONNECT);
        assertThat(hold.step(start.plusSeconds(60), false)).isEqualTo(Hold.Step.GIVE_UP);
        assertThat(hold.secondsLeft(start.plusSeconds(90))).isZero();
    }

    @Test
    void readyWinsEvenAtTheDeadline() {
        assertThat(hold.step(start.plusSeconds(60), true)).isEqualTo(Hold.Step.CONNECT);
    }
}
