package marmot.application.port.runtime;

import java.io.IOException;

public interface RconClient extends AutoCloseable {
    String sendCommand(String command) throws IOException;

    @Override
    void close() throws IOException;
}
