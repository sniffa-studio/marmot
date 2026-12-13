package marmot.application.reconcile.act.support;

import java.util.Map;
import org.jspecify.annotations.Nullable;
import marmot.domain.container.ContainerStats;
import marmot.domain.status.ReportedStats;

public final class LatestStats {
    private volatile Map<String, ContainerStats> byContainer = Map.of();

    public void replace(Map<String, ContainerStats> stats) {
        byContainer = Map.copyOf(stats);
    }

    public @Nullable ReportedStats reportedFor(String containerName) {
        ContainerStats stats = byContainer.get(containerName);
        if (stats == null) {
            return null;
        }
        return new ReportedStats(stats.cpuPercent(), stats.memoryUsedMb(), stats.memoryLimitMb(), 0, 0);
    }
}
