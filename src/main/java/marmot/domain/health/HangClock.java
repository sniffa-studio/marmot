package marmot.domain.health;

import java.time.Duration;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

public record HangClock(@Nullable Instant silentSince, Instant lastAnswer) {

    public static HangClock answeredAt(Instant now) {
        return new HangClock(null, now);
    }

    public HangClock silent() {
        return new HangClock(silentSince == null ? lastAnswer : silentSince, lastAnswer);
    }

    public boolean answering() {
        return silentSince == null;
    }

    public Duration silentFor(Instant now) {
        return silentSince == null ? Duration.ZERO : Duration.between(silentSince, now);
    }
}
