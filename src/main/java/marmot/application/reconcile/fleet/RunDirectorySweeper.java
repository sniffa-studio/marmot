package marmot.application.reconcile.fleet;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import marmot.application.port.runtime.ContainerRuntime;
import marmot.application.port.storage.ServerFiles;
import marmot.domain.server.DesiredServer;

public final class RunDirectorySweeper {
    private static final Logger LOGGER = LoggerFactory.getLogger(RunDirectorySweeper.class);

    private final ContainerRuntime runtime;
    private final ServerFiles files;

    public RunDirectorySweeper(ContainerRuntime runtime, ServerFiles files) {
        this.runtime = runtime;
        this.files = files;
    }

    public void sweep(List<DesiredServer> desired) {
        if (desired.isEmpty()) {
            return;
        }
        Set<String> wanted = desired.stream().map(DesiredServer::containerName).collect(Collectors.toSet());
        try {
            for (String orphan : files.orphanRunDirectories(wanted)) {
                if (runtime.exists(orphan)) {
                    LOGGER.warn(
                            "run directory {} belongs to no server this node knows about, but a "
                                    + "container of that name is still here - leaving it alone",
                            orphan);
                    continue;
                }
                LOGGER.info("removing orphaned run directory {}", orphan);
                files.discardRunDirectory(orphan);
            }
        } catch (Exception e) {
            LOGGER.warn("could not sweep orphaned run directories", e);
        }
    }
}
