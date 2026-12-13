package marmot.application.port.backend;

import java.io.IOException;
import java.util.List;
import org.jspecify.annotations.Nullable;
import marmot.domain.server.DesiredServer;

public interface DesiredStateSource {
    List<DesiredServer> discoverServers(String nodeId) throws IOException;

    void watchServerChanges(String nodeId, ServerChangeListener listener);

    interface ServerChangeListener {
        void onChanged(String serverId, String reason);

        void onClosed(@Nullable Throwable error);
    }
}
