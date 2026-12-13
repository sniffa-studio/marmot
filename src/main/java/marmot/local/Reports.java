package marmot.local;

import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;
import marmot.application.port.backend.Heartbeat;
import marmot.domain.status.ReportedStats;
import marmot.domain.status.RunState;
import org.jspecify.annotations.Nullable;

final class Reports {
    record Status(RunState state, @Nullable String message, Instant at) {}

    private final Clock clock;
    private final Map<String, Status> statuses = new ConcurrentHashMap<>();
    private final Map<String, ReportedStats> stats = new ConcurrentHashMap<>();
    private final AtomicReference<@Nullable Heartbeat> heartbeat = new AtomicReference<>();

    Reports(Clock clock) {
        this.clock = clock;
    }

    void status(String server, RunState state, @Nullable String message, @Nullable ReportedStats latest) {
        statuses.put(server, new Status(state, message, clock.instant()));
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

    @Nullable Status status(String server) {
        return statuses.get(server);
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
    }
}
