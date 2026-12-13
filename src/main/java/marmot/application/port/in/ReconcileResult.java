package marmot.application.port.in;

public enum ReconcileResult {
    STARTED,
    STOPPED,
    ALREADY_SATISFIED,

    STANDBY,

    PREPARED,

    STARTING,

    RECONFIGURED,
    MAX_ATTEMPTS_REACHED,
    CRASH_LOOPING,
    HUNG,
    FAILED
}
