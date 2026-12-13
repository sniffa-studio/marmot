package marmot.adapter.minecraft;

import marmot.application.port.runtime.PortCheck;
import marmot.domain.server.DesiredServer;
import marmot.domain.server.Reach;

public final class PortReadiness {
    public static final PortCheck REAL = PortReadiness::accepts;

    private PortReadiness() {}

    public static boolean accepts(DesiredServer server) {
        return server.port() <= 0 || StatusPing.answers(Reach.host(server), Reach.gamePort(server));
    }

    public static boolean accepts(int hostPort) {
        return hostPort <= 0 || StatusPing.answers("127.0.0.1", hostPort);
    }
}
