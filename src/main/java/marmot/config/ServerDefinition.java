package marmot.config;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record ServerDefinition(
        @Nullable String image,
        @Nullable String type,
        @Nullable String version,
        @Nullable Integer port,
        @Nullable Integer memoryMb,
        @Nullable Map<String, String> env,
        @Nullable String state,
        @Nullable Boolean rcon,
        @Nullable Integer rconPort,
        @Nullable Boolean exposed,
        @Nullable String template,
        @Nullable List<String> layers,
        @Nullable String sleepAfter) {

    public static final String RUNNING = "running";

    public static final String STOPPED = "stopped";

    public static final String ASLEEP = "asleep";

    public ServerDefinition withState(String newState) {
        return new ServerDefinition(image, type, version, port, memoryMb, env, newState, rcon, rconPort, exposed,
                template, layers, sleepAfter);
    }

    public ServerDefinition withMemoryMb(@Nullable Integer newMemoryMb) {
        return new ServerDefinition(image, type, version, port, newMemoryMb, env, state, rcon, rconPort, exposed,
                template, layers, sleepAfter);
    }

    public ServerDefinition withEnv(@Nullable Map<String, String> newEnv) {
        return new ServerDefinition(image, type, version, port, memoryMb, newEnv, state, rcon, rconPort, exposed,
                template, layers, sleepAfter);
    }

    public ServerDefinition withSleepAfter(@Nullable String newSleepAfter) {
        return new ServerDefinition(image, type, version, port, memoryMb, env, state, rcon, rconPort, exposed,
                template, layers, newSleepAfter);
    }

    public boolean stopped() {
        return STOPPED.equalsIgnoreCase(state) || asleep();
    }

    public boolean asleep() {
        return ASLEEP.equalsIgnoreCase(state);
    }

    public static boolean knownState(@Nullable String value) {
        return value == null
                || RUNNING.equalsIgnoreCase(value)
                || STOPPED.equalsIgnoreCase(value)
                || ASLEEP.equalsIgnoreCase(value);
    }
}
