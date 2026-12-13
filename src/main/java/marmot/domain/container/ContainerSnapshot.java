package marmot.domain.container;

import java.time.Instant;

public record ContainerSnapshot(
        boolean exists,
        boolean running,
        int restartCount,
        String specLabel,
        int exitCode,
        boolean paused,
        Instant finishedAt) {
    public static final ContainerSnapshot MISSING = new ContainerSnapshot(false, false, 0, null, 0, false, null);

    public ContainerSnapshot(
            boolean exists, boolean running, int restartCount, String specLabel, int exitCode, boolean paused) {
        this(exists, running, restartCount, specLabel, exitCode, paused, null);
    }

    public ContainerSnapshot(boolean exists, boolean running, int restartCount, String specLabel, int exitCode) {
        this(exists, running, restartCount, specLabel, exitCode, false);
    }

    public ContainerSnapshot(boolean exists, boolean running, int restartCount, String specLabel) {
        this(exists, running, restartCount, specLabel, 0);
    }

    public boolean stoppedCleanly() {
        return exists && !running && exitCode == 0;
    }

    public boolean stoppedBefore(Instant moment) {
        return exists && !running && finishedAt != null && finishedAt.isBefore(moment);
    }
}
