package marmot.application.port.runtime;

import java.io.IOException;

public interface RconConnector {
    RconClient connect(String host, int port, String password) throws IOException;
}
