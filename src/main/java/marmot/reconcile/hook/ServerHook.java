package marmot.reconcile.hook;

import java.util.List;
import marmot.domain.server.DesiredServer;

public interface ServerHook {
    default void beforeCreate(DesiredServer server, List<DesiredServer> knownServers) {}

    default void whileRunning(DesiredServer server) {}
}
