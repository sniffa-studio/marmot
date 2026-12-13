package marmot.fake;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import marmot.application.port.runtime.RconClient;
import marmot.application.port.runtime.RconConnector;

public final class FakeRconConnector implements RconConnector {
    public final List<String> connectedTo = new ArrayList<>();
    public final List<String> commandsSent = new ArrayList<>();
    public final Map<String, String> responses = new HashMap<>();
    public boolean failConnect;

    @Override
    public RconClient connect(String host, int port, String password) throws IOException {
        if (failConnect) {
            throw new IOException("simulated RCON connect failure");
        }
        connectedTo.add(host + ":" + port);
        return new RconClient() {
            @Override
            public String sendCommand(String command) {
                commandsSent.add(command);
                return responses.getOrDefault(command, "");
            }

            @Override
            public void close() {}
        };
    }
}
