package marmot.application.port.storage;

import java.io.IOException;
import java.util.List;
import java.util.Set;
import marmot.domain.server.DesiredServer;

public interface ServerFiles {
    void prepare(DesiredServer server) throws IOException, InterruptedException;

    void discard(DesiredServer server) throws IOException;

    void whileRunning(DesiredServer server);

    List<String> orphanRunDirectories(Set<String> wanted) throws IOException;

    void discardRunDirectory(String containerName) throws IOException;
}
