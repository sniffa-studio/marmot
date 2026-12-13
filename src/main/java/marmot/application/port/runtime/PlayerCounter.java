package marmot.application.port.runtime;

import marmot.domain.server.DesiredServer;
import marmot.domain.status.Players;

@FunctionalInterface
public interface PlayerCounter {
    Players count(DesiredServer server);
}
