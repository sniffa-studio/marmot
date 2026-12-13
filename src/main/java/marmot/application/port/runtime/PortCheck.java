package marmot.application.port.runtime;

import marmot.domain.server.DesiredServer;

@FunctionalInterface
public interface PortCheck {
    boolean accepts(DesiredServer server);
}
