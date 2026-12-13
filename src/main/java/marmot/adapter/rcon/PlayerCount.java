package marmot.adapter.rcon;

import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import marmot.application.port.runtime.RconClient;
import marmot.application.port.runtime.RconConnector;
import marmot.domain.server.DesiredServer;
import marmot.domain.server.Reach;

public final class PlayerCount {
    private static final Logger LOGGER = LoggerFactory.getLogger(PlayerCount.class);

    private static final Pattern PATTERN = Pattern.compile("There are (\\d+)\\D*(\\d+) players");

    public static final PlayerCount UNKNOWN = new PlayerCount(0, 0);

    private final int online;
    private final int max;

    private PlayerCount(int online, int max) {
        this.online = online;
        this.max = max;
    }

    public int online() {
        return online;
    }

    public int max() {
        return max;
    }

    public static PlayerCount fetch(RconConnector connector, DesiredServer server) {
        if (!server.hasRcon()) {
            return UNKNOWN;
        }
        try (RconClient rcon = connector.connect(Reach.host(server), Reach.rconPort(server), server.rconPassword())) {
            return parse(rcon.sendCommand("list"));
        } catch (Exception e) {
            LOGGER.warn("failed to fetch player count for server {}, reporting 0/0", server.id(), e);
        }
        return UNKNOWN;
    }

    public static PlayerCount parse(String listOutput) {
        Matcher matcher = PATTERN.matcher(listOutput == null ? "" : listOutput);
        if (matcher.find()) {
            return new PlayerCount(Integer.parseInt(matcher.group(1)), Integer.parseInt(matcher.group(2)));
        }
        return UNKNOWN;
    }
}
