package marmot.health;

import java.time.Clock;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import marmot.domain.health.CrashLoopRule;
import marmot.domain.health.RestartHistory;

public final class RestartWindow {
    public static final Duration WINDOW = CrashLoopRule.DEFAULT.window();

    private final Clock clock;
    private final Map<String, RestartHistory> seen = new ConcurrentHashMap<>();

    public RestartWindow(Clock clock) {
        this.clock = clock;
    }

    public int recent(String containerName, int total) {
        RestartHistory history = seen.getOrDefault(containerName, RestartHistory.startingAt(total))
                .observe(total, clock.instant(), WINDOW);
        seen.put(containerName, history);
        return history.recent();
    }

    public void forget(String containerName) {
        seen.remove(containerName);
    }
}
