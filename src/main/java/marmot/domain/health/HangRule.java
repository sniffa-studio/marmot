package marmot.domain.health;

import java.time.Duration;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

public record HangRule(Duration limit, Duration probeEvery) {

    public static final HangRule DEFAULT = new HangRule(Duration.ofMinutes(3), Duration.ofMinutes(1));

    public boolean mayProbe(@Nullable HangClock clock, Instant now) {
        return clock == null
                || !clock.answering()
                || !now.isBefore(clock.lastAnswer().plus(probeEvery));
    }

    public boolean hung(HangClock clock, Instant now) {
        Instant since = clock.silentSince();
        return since != null && !since.plus(limit).isAfter(now);
    }
}
