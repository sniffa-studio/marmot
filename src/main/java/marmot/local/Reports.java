package marmot.local;

import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import marmot.application.port.backend.Heartbeat;
import marmot.domain.status.ReportedStats;
import marmot.domain.status.RunState;
import org.jspecify.annotations.Nullable;

final class Reports {
    record Status(RunState state, @Nullable String message, Instant at, long sequence) {}

    private final Clock clock;
    private final Map<String, Status> statuses = new ConcurrentHashMap<>();
    private final Map<String, ReportedStats> stats = new ConcurrentHashMap<>();
    private final Map<String, Long> changes = new ConcurrentHashMap<>();
    private final AtomicLong sequence = new AtomicLong();
    private final AtomicReference<@Nullable Heartbeat> heartbeat = new AtomicReference<>();

    Reports(Clock clock) {
        this.clock = clock;
    }

    void status(String server, RunState state, @Nullable String message, @Nullable ReportedStats latest) {
        statuses.put(server, new Status(state, message, clock.instant(), sequence.incrementAndGet()));
        if (latest != null) {
            stats.put(server, latest);
        }
        if (state != RunState.RUNNING) {
            stats.remove(server);
        }
    }

    void stats(String server, ReportedStats latest) {
        stats.put(server, latest);
    }

    void heartbeat(Heartbeat latest) {
        heartbeat.set(latest);
    }

    void changed(String server) {
        changes.put(server, sequence.incrementAndGet());
    }

    @Nullable Status status(String server) {
        Status status = statuses.get(server);
        if (status == null || status.sequence() < changes.getOrDefault(server, 0L)) {
            return null;
        }
        return status;
    }

    boolean changedSinceLastReport(String server) {
        return changes.containsKey(server) && status(server) == null;
    }

    @Nullable ReportedStats stats(String server) {
        return stats.get(server);
    }

    @Nullable Heartbeat heartbeat() {
        return heartbeat.get();
    }

    void forget(String server) {
        statuses.remove(server);
        stats.remove(server);
        changes.remove(server);
    }
}
