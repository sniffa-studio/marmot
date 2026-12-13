package marmot.local;

import java.time.Duration;
import java.time.Instant;
import marmot.config.ServerDefinition;
import marmot.domain.server.DesiredServer;
import marmot.domain.status.ReportedStats;
import marmot.domain.status.RunState;
import org.jspecify.annotations.Nullable;

public record ServerView(
        String name,
        Origin origin,
        ServerDefinition definition,
        DesiredServer desired,
        @Nullable RunState state,
        @Nullable String message,
        @Nullable ReportedStats stats,
        @Nullable Instant reportedAt,
        Duration sleepAfter,
        boolean changing) {

    public static final String RUNNING = "running";
    public static final String STARTING = "starting";
    public static final String STOPPING = "stopping";
    public static final String STOPPED = "stopped";
    public static final String FAILED = "failed";

    public String status() {
        if (state == RunState.FAILED) {
            return FAILED;
        }
        if (desired.desiredState() == DesiredServer.DesiredState.RUNNING) {
            return state == RunState.RUNNING ? RUNNING : STARTING;
        }
        if (state == RunState.RUNNING || (state == null && changing)) {
            return STOPPING;
        }
        return STOPPED;
    }

    public enum Origin {
        CONFIG,
        API
    }
}
