package marmot.domain.command;

import java.util.Map;

public record PendingCommand(String id, String serverId, Type type, String commandText, Map<String, String> args) {
    public PendingCommand {
        args = args == null ? Map.of() : Map.copyOf(args);
    }

    public PendingCommand(String id, String serverId, Type type, String commandText) {
        this(id, serverId, type, commandText, Map.of());
    }

    public enum Type {
        CONSOLE_TAIL,
        EXECUTE,
        STATS,
        RESTART
    }
}
