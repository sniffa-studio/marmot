package marmot.adapter.rcon;

import java.io.IOException;
import java.time.Duration;
import marmot.application.port.runtime.RconClient;
import marmot.application.port.runtime.RconConnector;

public final class DefaultRconConnector implements RconConnector {
    private final Duration timeout;

    public DefaultRconConnector(Duration timeout) {
        this.timeout = timeout;
    }

    @Override
    public RconClient connect(String host, int port, String password) throws IOException {
        return SourceRconClient.connect(host, port, password, timeout);
    }
}
