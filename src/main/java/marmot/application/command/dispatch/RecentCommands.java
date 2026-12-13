package marmot.application.command.dispatch;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import org.jspecify.annotations.Nullable;

public final class RecentCommands {
    private final Map<String, Boolean> handled;
    private final Map<String, CommandResult> unreported;
    private final Set<String> running = new HashSet<>();

    public RecentCommands(int capacity) {
        this.handled = bounded(capacity);
        this.unreported = bounded(capacity);
    }

    private static <V> Map<String, V> bounded(int capacity) {
        return new LinkedHashMap<>(capacity, 0.75f, false) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<String, V> eldest) {
                return size() > capacity;
            }
        };
    }

    public synchronized boolean begin(String commandId) {
        if (handled.containsKey(commandId) || running.contains(commandId)) {
            return false;
        }
        return running.add(commandId);
    }

    public synchronized @Nullable CommandResult unreported(String commandId) {
        return unreported.get(commandId);
    }

    public synchronized void reported(String commandId) {
        unreported.remove(commandId);
        handled.put(commandId, Boolean.TRUE);
    }

    public synchronized void notReported(String commandId, CommandResult outcome) {
        unreported.put(commandId, outcome);
    }

    public synchronized void end(String commandId) {
        running.remove(commandId);
    }
}
