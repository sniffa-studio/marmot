package marmot.adapter.minecraft;

import java.util.Locale;
import marmot.application.port.runtime.LivenessCheck;
import marmot.application.port.runtime.RconClient;
import marmot.application.port.runtime.RconConnector;
import marmot.domain.server.DesiredServer;
import marmot.domain.server.Reach;
import marmot.files.directory.ServerDirectories;

public final class MinecraftLiveness implements LivenessCheck {
    @FunctionalInterface
    interface Ping {
        boolean answers(String host, int port);
    }

    private final RconConnector connector;

    public MinecraftLiveness(RconConnector connector) {
        this.connector = connector;
    }

    @Override
    public boolean answers(DesiredServer server) {
        return answers(server, connector, StatusPing::answers);
    }

    static boolean answers(DesiredServer server, RconConnector connector, Ping ping) {
        if (server.proxy()) {
            return ping.answers(Reach.host(server), Reach.gamePort(server));
        }
        String reply;
        try (RconClient rcon = connector.connect(Reach.host(server), Reach.rconPort(server), server.rconPassword())) {
            reply = rcon.sendCommand("list");
        } catch (Exception e) {
            return false;
        }
        if (!ServerDirectories.isDynamic(server.template())) {
            return true;
        }
        return !stuckReply(reply) && ping.answers(Reach.host(server), Reach.gamePort(server));
    }

    static boolean stuckReply(String reply) {
        return reply != null && reply.toLowerCase(Locale.ROOT).contains("cannot perform command async");
    }
}
