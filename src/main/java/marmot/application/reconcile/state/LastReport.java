package marmot.application.reconcile.state;

import java.time.Duration;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import marmot.domain.status.RunState;

public record LastReport(RunState state, @Nullable String detail, long atNanos) {
    public boolean repeatedBy(RunState next, @Nullable String nextDetail, long nowNanos, Duration repeatEvery) {
        return state == next && Objects.equals(detail, nextDetail) && nowNanos - atNanos < repeatEvery.toNanos();
    }
}
