package marmot.adapter.rcon;

import marmot.application.port.runtime.PlayerCounter;
import marmot.application.port.runtime.RconConnector;
import marmot.domain.server.DesiredServer;
import marmot.domain.status.Players;

public final class RconPlayerCounter implements PlayerCounter {
    private final RconConnector connector;

    public RconPlayerCounter(RconConnector connector) {
        this.connector = connector;
    }

    @Override
    public Players count(DesiredServer server) {
        PlayerCount count = PlayerCount.fetch(connector, server);
        return new Players(count.online(), count.max());
    }
}
