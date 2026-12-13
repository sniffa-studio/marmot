package marmot.application.port.runtime;

import marmot.domain.server.DesiredServer;

@FunctionalInterface
public interface LivenessCheck {
    boolean answers(DesiredServer server);
}
