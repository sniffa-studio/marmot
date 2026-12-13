package marmot.config;

import java.util.HashMap;
import java.util.Map;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

public final class ConfigValidation {
    public static final Pattern NAME = Pattern.compile("[a-z0-9][a-z0-9_.-]{0,62}");

    private ConfigValidation() {}

    static void check(MarmotConfig config) {
        if (!NAME.matcher(config.node()).matches()) {
            throw new ConfigException("node must be a lower case name like node-1, got " + config.node());
        }
        if (!NAME.matcher(config.network()).matches()) {
            throw new ConfigException("network must be a lower case name like marmot, got " + config.network());
        }
        if (config.syncIntervalSeconds() < 1) {
            throw new ConfigException("sync-interval-seconds must be at least 1");
        }
        config.templates().forEach((name, template) -> {
            requireName("template", name);
            SleepAfter.parse(template.sleepAfter());
        });
        Map<Integer, String> ports = new HashMap<>();
        config.servers().forEach((name, server) -> {
            requireName("server", name);
            checkServer(name, server, config);
            claim(ports, server.port(), name);
            claim(ports, rconPortOf(server, config), name);
        });
    }

    public static void checkServer(String name, ServerDefinition server, MarmotConfig config) {
        Integer port = server.port();
        if (port == null || port < 1 || port > 65535) {
            throw new ConfigException("server " + name + " needs a port between 1 and 65535");
        }
        if (!ServerDefinition.knownState(server.state())) {
            throw new ConfigException(
                    "server " + name + " has state " + server.state() + ", use running, stopped or asleep");
        }
        SleepAfter.parse(server.sleepAfter());
        if (server.template() != null && !config.templates().containsKey(server.template())) {
            throw new ConfigException("server " + name + " uses template " + server.template()
                    + ", which is not listed under templates");
        }
        if (server.memoryMb() != null && server.memoryMb() < 0) {
            throw new ConfigException("server " + name + " has a negative memory-mb");
        }
        int rcon = rconPortOf(server, config);
        if (rcon < 0 || rcon > 65535) {
            throw new ConfigException("server " + name + " gets rcon port " + rcon + ", set rcon-port");
        }
    }

    public static int rconPortOf(ServerDefinition server, MarmotConfig config) {
        return Servers.rconPort(server, server.template() == null ? null : config.templates().get(server.template()));
    }

    public static void requireName(String what, String name) {
        if (!NAME.matcher(name).matches()) {
            throw new ConfigException(what + " name '" + name
                    + "' must be lower case letters, digits, '-', '_' or '.', at most 63 characters");
        }
    }

    private static void claim(Map<Integer, String> ports, @Nullable Integer port, String server) {
        if (port == null || port == 0) {
            return;
        }
        String other = ports.putIfAbsent(port, server);
        if (other != null && !other.equals(server)) {
            throw new ConfigException("port " + port + " is used by both " + other + " and " + server);
        }
    }
}
