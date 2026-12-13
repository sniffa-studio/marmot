package marmot.application.port.backend;

import java.io.IOException;
import java.util.List;
import org.jspecify.annotations.Nullable;
import marmot.domain.status.ReportedStats;

public interface StatsPublisher {
    void watchStatsInterest(String nodeId, StatsInterestListener listener);

    void pushStats(String nodeId, List<ServerStatsSample> samples) throws IOException;

    interface StatsInterestListener {
        void onInterval(int sampleIntervalSeconds);

        void onClosed(@Nullable Throwable error);
    }

    record ServerStatsSample(String serverId, ReportedStats stats) {}
}
