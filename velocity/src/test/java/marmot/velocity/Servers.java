package marmot.velocity;

import org.jspecify.annotations.Nullable;

final class Servers {
    private Servers() {}

    static Discovered server(String name, @Nullable String group, String state, int players, int max) {
        return new Discovered(name, group, state, "running".equals(state), false, players, max,
                name + ":25565", "127.0.0.1:" + (25600 + Math.abs(name.hashCode() % 100)));
    }
}
