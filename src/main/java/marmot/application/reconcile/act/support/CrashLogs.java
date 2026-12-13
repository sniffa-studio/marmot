package marmot.application.reconcile.act.support;

import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import marmot.application.port.runtime.ContainerRuntime;

public final class CrashLogs {
    private static final Logger LOGGER = LoggerFactory.getLogger(CrashLogs.class);
    private static final int LINES = 20;

    private final ContainerRuntime runtime;

    public CrashLogs(ContainerRuntime runtime) {
        this.runtime = runtime;
    }

    public @Nullable String of(String containerName) {
        try {
            return runtime.logs(containerName, LINES);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        } catch (Exception e) {
            LOGGER.warn("could not fetch crash logs for {}", containerName, e);
            return null;
        }
    }
}
