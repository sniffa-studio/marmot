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
        Duration sleepAfter) {

    public enum Origin {
        CONFIG,
        API
    }
}
