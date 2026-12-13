package marmot.backend;

import java.io.IOException;
import java.util.List;
import java.util.Optional;
import marmot.application.port.backend.DesiredStateSource;
import marmot.domain.server.DesiredServer;

public final class KnownServers {
    private final DesiredStateSource backend;
    private final String nodeId;
    private volatile List<DesiredServer> servers = List.of();

    public KnownServers(DesiredStateSource backend, String nodeId) {
        this.backend = backend;
        this.nodeId = nodeId;
    }

    public void update(List<DesiredServer> latest) {
        servers = List.copyOf(latest);
    }

    public List<DesiredServer> all() {
        return servers;
    }

    public Optional<DesiredServer> byId(String serverId) throws IOException {
        Optional<DesiredServer> cached = find(servers, serverId);
        if (cached.isPresent()) {
            return cached;
        }
        return fresh(serverId);
    }

    public Optional<DesiredServer> fresh(String serverId) throws IOException {
        List<DesiredServer> latest = backend.discoverServers(nodeId);
        update(latest);
        return find(latest, serverId);
    }

    private static Optional<DesiredServer> find(List<DesiredServer> list, String serverId) {
        return list.stream().filter(server -> server.id().equals(serverId)).findFirst();
    }
}
