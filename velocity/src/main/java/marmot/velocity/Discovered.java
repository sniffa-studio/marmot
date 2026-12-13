package marmot.velocity;

import org.jspecify.annotations.Nullable;

public record Discovered(
        String name,
        @Nullable String group,
        String state,
        boolean ready,
        boolean proxy,
        int players,
        int maxPlayers,
        String address,
        String hostAddress) {

    public static final String RUNNING = "running";

    public static final String STARTING = "starting";

    public boolean needsWake() {
        return !RUNNING.equals(state) && !STARTING.equals(state);
    }

    public String addressFor(AddressMode mode) {
        return mode == AddressMode.HOST ? hostAddress : address;
    }
}
