package marmot.domain.server;

public final class Reach {
    public static final int GAME_PORT = 25565;

    public static final int PROXY_PORT = 25577;

    public static final int RCON_PORT = 25575;

    private static volatile boolean throughNetwork;

    private Reach() {}

    public static void throughNetwork(boolean enabled) {
        throughNetwork = enabled;
    }

    public static boolean throughNetwork() {
        return throughNetwork;
    }

    public static String host(DesiredServer server) {
        return throughNetwork ? server.containerName() : "127.0.0.1";
    }

    public static int gamePort(DesiredServer server) {
        if (!throughNetwork) {
            return server.port();
        }
        return server.proxy() ? PROXY_PORT : GAME_PORT;
    }

    public static int rconPort(DesiredServer server) {
        return throughNetwork ? RCON_PORT : server.rconPort();
    }
}
