package marmot.domain.health;

import java.time.Duration;

public record CrashLoopRule(int threshold, Duration window) {

    public static final CrashLoopRule DEFAULT = new CrashLoopRule(5, Duration.ofMinutes(15));

    public boolean crashLooping(int recentRestarts) {
        return recentRestarts >= threshold;
    }

    public String describe(int recentRestarts) {
        return recentRestarts + " restarts (threshold " + threshold + ")";
    }
}
