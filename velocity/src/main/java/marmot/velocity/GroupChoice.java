package marmot.velocity;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;

public record GroupChoice(Kind kind, String server) {

    public enum Kind {
        CONNECT,
        WAIT,
        WAKE
    }

    public static Optional<GroupChoice> pick(
            String group, List<Discovered> discovered, Map<String, Integer> connected, Predicate<String> ready) {
        List<Discovered> members = discovered.stream()
                .filter(server -> group.equals(server.group()) && !server.proxy())
                .sorted(Comparator.comparing(Discovered::name))
                .toList();
        Optional<Discovered> open = members.stream()
                .filter(server -> !server.needsWake() && ready.test(server.name()))
                .filter(server -> server.maxPlayers() <= 0
                        || players(server, connected) < server.maxPlayers())
                .min(Comparator.comparingInt((Discovered server) -> players(server, connected))
                        .thenComparing(Discovered::name));
        if (open.isPresent()) {
            return Optional.of(new GroupChoice(Kind.CONNECT, open.get().name()));
        }
        Optional<Discovered> starting = members.stream()
                .filter(server -> Discovered.STARTING.equals(server.state()))
                .findFirst();
        if (starting.isPresent()) {
            return Optional.of(new GroupChoice(Kind.WAIT, starting.get().name()));
        }
        return members.stream()
                .filter(Discovered::needsWake)
                .filter(server -> !"failed".equals(server.state()))
                .findFirst()
                .map(server -> new GroupChoice(Kind.WAKE, server.name()));
    }

    private static int players(Discovered server, Map<String, Integer> connected) {
        return Math.max(server.players(), connected.getOrDefault(server.name(), 0));
    }
}
