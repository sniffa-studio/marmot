package marmot.domain.status;

public record ReportedStats(
        double cpuPercent, long memoryUsedMb, long memoryLimitMb, int playersOnline, int playersMax) {}
