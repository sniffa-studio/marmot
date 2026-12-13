package marmot.reconcile.assembly;

import java.io.IOException;
import java.nio.file.Path;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import marmot.application.port.backend.Heartbeat;
import marmot.application.port.backend.StatusPublisher;
import marmot.application.reconcile.fleet.FleetHeartbeat;
import marmot.files.directory.ServerDirectories;
import marmot.host.HostCapacity;

final class NodeHeartbeat implements FleetHeartbeat {
    private static final Logger LOGGER = LoggerFactory.getLogger(NodeHeartbeat.class);

    private final StatusPublisher backend;
    private final String nodeId;
    private final ServerDirectories directories;

    private final HostCapacity hostCapacity;

    NodeHeartbeat(StatusPublisher backend, String nodeId, ServerDirectories directories) {
        this.backend = backend;
        this.nodeId = nodeId;
        this.directories = directories;
        this.hostCapacity = new HostCapacity(Path.of(directories.staticRoot()));
    }

    @Override
    public void beat(int serverCount) {
        try {
            backend.heartbeat(new Heartbeat(
                    nodeId,
                    serverCount,
                    hostCapacity.read(),
                    directories.availableTemplates()));
        } catch (IOException e) {
            LOGGER.warn("heartbeat failed", e);
        }
    }
}
