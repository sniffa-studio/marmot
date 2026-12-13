package marmot.reconcile.hook;

import java.util.List;
import marmot.domain.server.DesiredServer;
import marmot.files.directory.ServerDirectories;

public final class ProxyForwardingHook implements ServerHook {
    private final ServerDirectories directories;

    public ProxyForwardingHook(ServerDirectories directories) {
        this.directories = directories;
    }

    @Override
    public void beforeCreate(DesiredServer server, List<DesiredServer> knownServers) {
        VelocityForwarding.ensureReachableThroughProxy(server, knownServers, directories);
    }
}
