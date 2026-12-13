package marmot.local;

import java.util.Map;
import java.util.Objects;
import marmot.config.ConfigException;
import marmot.config.ConfigValidation;
import marmot.config.MarmotConfig;
import marmot.config.ServerDefinition;
import marmot.config.SleepAfter;

final class LocalValidation {
    private LocalValidation() {}

    static void checkNew(
            String name, ServerDefinition server, Map<String, ServerDefinition> existing, MarmotConfig config) {
        try {
            ConfigValidation.requireName("server", name);
            ConfigValidation.checkServer(name, server, config);
            if (server.layers() != null) {
                server.layers().forEach(layer -> ConfigValidation.requireName("layer", layer));
            }
        } catch (ConfigException e) {
            throw new LocalProblem(LocalProblem.Kind.INVALID, String.valueOf(e.getMessage()));
        }
        if (existing.containsKey(name)) {
            throw new LocalProblem(LocalProblem.Kind.CONFLICT, "a server named " + name + " already exists");
        }
        int port = Objects.requireNonNull(server.port(), "port");
        int rcon = ConfigValidation.rconPortOf(server, config);
        for (Map.Entry<String, ServerDefinition> other : existing.entrySet()) {
            ServerDefinition taken = other.getValue();
            int takenRcon = ConfigValidation.rconPortOf(taken, config);
            Integer takenPort = taken.port();
            if ((takenPort != null && (takenPort == port || takenPort == rcon))
                    || (takenRcon != 0 && (takenRcon == port || takenRcon == rcon))) {
                throw new LocalProblem(
                        LocalProblem.Kind.CONFLICT,
                        "port " + port + " or its rcon port " + rcon + " is already used by " + other.getKey());
            }
        }
    }

    static void checkChange(String name, ServerStore.Change change) {
        if (!ServerDefinition.knownState(change.state())) {
            throw new LocalProblem(LocalProblem.Kind.INVALID, "state must be running, stopped or asleep");
        }
        if (change.memoryMb() != null && change.memoryMb() < 0) {
            throw new LocalProblem(LocalProblem.Kind.INVALID, "memory-mb must not be negative");
        }
        if (change.sleepAfter() != null) {
            try {
                SleepAfter.parse(change.sleepAfter());
            } catch (ConfigException e) {
                throw new LocalProblem(LocalProblem.Kind.INVALID, String.valueOf(e.getMessage()));
            }
        }
    }
}
