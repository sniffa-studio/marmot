package marmot.domain.status;

public record ServerStatus(RunState state, int attempts, String lastLogs, int startupTicks, long failedAtMillis) {
    public ServerStatus(RunState state, int attempts, String lastLogs, int startupTicks) {
        this(state, attempts, lastLogs, startupTicks, 0);
    }

    public ServerStatus(RunState state, int attempts) {
        this(state, attempts, null, 0);
    }

    public ServerStatus(RunState state, int attempts, String lastLogs) {
        this(state, attempts, lastLogs, 0);
    }
}
