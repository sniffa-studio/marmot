package marmot.health;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class RestartWindowTest {

    private static final Instant START = Instant.parse("2026-10-14T12:00:00Z");

    @Test
    void theFirstLookIsOnlyABaseline() {
        RestartWindow window = new RestartWindow(Clock.fixed(START, ZoneOffset.UTC));

        assertEquals(0, window.recent("lobby-1", 40));
    }

    @Test
    void countsRestartsSeenAfterTheBaseline() {
        RestartWindow window = new RestartWindow(Clock.fixed(START, ZoneOffset.UTC));

        window.recent("lobby-1", 2);

        assertEquals(3, window.recent("lobby-1", 5));
    }

    @Test
    void restartsLeaveTheWindowWithTime() {
        MutableClock clock = new MutableClock(START);
        RestartWindow window = new RestartWindow(clock);
        window.recent("lobby-1", 0);
        window.recent("lobby-1", 2);

        clock.now = START.plus(RestartWindow.WINDOW).plus(Duration.ofSeconds(1));

        assertEquals(1, window.recent("lobby-1", 3));
    }

    @Test
    void aRecreatedContainerStartsOver() {
        RestartWindow window = new RestartWindow(Clock.fixed(START, ZoneOffset.UTC));
        window.recent("lobby-1", 0);
        window.recent("lobby-1", 4);

        assertEquals(0, window.recent("lobby-1", 0));
        assertEquals(1, window.recent("lobby-1", 1));
    }

    @Test
    void forgettingDropsWhatWasSeen() {
        RestartWindow window = new RestartWindow(Clock.fixed(START, ZoneOffset.UTC));
        window.recent("lobby-1", 0);
        window.recent("lobby-1", 4);

        window.forget("lobby-1");

        assertEquals(0, window.recent("lobby-1", 9));
    }

    private static final class MutableClock extends Clock {

        private Instant now;

        private MutableClock(Instant now) {
            this.now = now;
        }

        @Override
        public java.time.ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
