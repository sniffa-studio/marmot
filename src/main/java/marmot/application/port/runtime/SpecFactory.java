package marmot.application.port.runtime;

import marmot.domain.container.ContainerSpec;
import marmot.domain.server.DesiredServer;

public interface SpecFactory {
    ContainerSpec forRun(DesiredServer server);

    String fingerprint(DesiredServer server);
}
