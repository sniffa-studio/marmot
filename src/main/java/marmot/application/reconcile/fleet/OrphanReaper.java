package marmot.application.reconcile.fleet;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import marmot.application.port.runtime.ContainerRuntime;
import marmot.concurrency.KeyedLanes;
import marmot.domain.server.DesiredServer;

public final class OrphanReaper {
    private static final Logger LOGGER = LoggerFactory.getLogger(OrphanReaper.class);

    private final ContainerRuntime runtime;
    private final KeyedLanes lanes;

    public OrphanReaper(ContainerRuntime runtime, KeyedLanes lanes) {
        this.runtime = runtime;
        this.lanes = lanes;
    }

    public void reap(List<DesiredServer> desired) {
        Set<String> wanted = desired.stream().map(DesiredServer::containerName).collect(Collectors.toSet());
        List<String> labelled;
        try {
            labelled = runtime.specContainers();
        } catch (Exception e) {
            LOGGER.warn("could not list the containers this agent started, skipping the orphan check", e);
            return;
        }
        for (String name : labelled) {
            if (!wanted.contains(name)) {
                lanes.submit(name, () -> remove(name));
            }
        }
    }

    private void remove(String containerName) {
        LOGGER.warn(
                "container {} belongs to no server this node is supposed to have, stopping and removing it",
                containerName);
        try {
            runtime.stopAndRemove(containerName);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            LOGGER.warn("could not remove orphaned container {}", containerName, e);
        }
    }
}
