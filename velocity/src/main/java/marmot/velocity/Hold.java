package marmot.velocity;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

public record Hold(UUID player, String target, Instant started, Duration timeout) {

    public enum Step {
        CONNECT,
        WAIT,
        GIVE_UP
    }

    public Step step(Instant now, boolean ready) {
        if (ready) {
            return Step.CONNECT;
        }
        if (!now.isBefore(started.plus(timeout))) {
            return Step.GIVE_UP;
        }
        return Step.WAIT;
    }

    public long secondsLeft(Instant now) {
        long left = Duration.between(now, started.plus(timeout)).toSeconds();
        return Math.max(0, left);
    }
}
