package marmot.application.port.backend;

import java.io.IOException;
import org.jspecify.annotations.Nullable;
import marmot.domain.status.ReportedStats;
import marmot.domain.status.RunState;

public interface StatusPublisher {
    void reportStatus(String serverId, RunState state, @Nullable String message, @Nullable ReportedStats stats)
            throws IOException;

    void heartbeat(Heartbeat heartbeat) throws IOException;
}
