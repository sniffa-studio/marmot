package marmot.local;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.SerializationFeature;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import marmot.config.ServerDefinition;
import org.jspecify.annotations.Nullable;

public final class ServerStore {
    static final ObjectMapper JSON = new ObjectMapper()
            .setPropertyNamingStrategy(PropertyNamingStrategies.KEBAB_CASE)
            .setDefaultPropertyInclusion(JsonInclude.Include.NON_NULL)
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .enable(SerializationFeature.INDENT_OUTPUT);

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Change(
            @Nullable String state,
            @Nullable Integer memoryMb,
            @Nullable Map<String, String> env,
            @Nullable String sleepAfter) {

        public Change(@Nullable String state, @Nullable Integer memoryMb, @Nullable Map<String, String> env) {
            this(state, memoryMb, env, null);
        }

        ServerDefinition applyTo(ServerDefinition server) {
            ServerDefinition result = server;
            if (state != null) {
                result = result.withState(state);
            }
            if (memoryMb != null) {
                result = result.withMemoryMb(memoryMb);
            }
            if (env != null) {
                result = result.withEnv(env);
            }
            if (sleepAfter != null) {
                result = result.withSleepAfter(sleepAfter);
            }
            return result;
        }

        Change merge(Change newer) {
            return new Change(
                    newer.state != null ? newer.state : state,
                    newer.memoryMb != null ? newer.memoryMb : memoryMb,
                    newer.env != null ? newer.env : env,
                    newer.sleepAfter != null ? newer.sleepAfter : sleepAfter);
        }
    }

    record Contents(
            @Nullable Map<String, ServerDefinition> created, @Nullable Map<String, Change> overrides) {}

    private final Path file;
    private final Map<String, ServerDefinition> created = new LinkedHashMap<>();
    private final Map<String, Change> overrides = new LinkedHashMap<>();

    public ServerStore(Path file) throws IOException {
        this.file = file;
        if (Files.isRegularFile(file)) {
            Contents contents = JSON.readValue(file.toFile(), Contents.class);
            if (contents.created() != null) {
                created.putAll(contents.created());
            }
            if (contents.overrides() != null) {
                overrides.putAll(contents.overrides());
            }
        }
    }

    public synchronized Map<String, ServerDefinition> created() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(created));
    }

    public synchronized Map<String, Change> overrides() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(overrides));
    }

    public synchronized void create(String name, ServerDefinition server) throws IOException {
        created.put(name, server);
        save();
    }

    public synchronized boolean remove(String name) throws IOException {
        boolean removed = created.remove(name) != null;
        overrides.remove(name);
        save();
        return removed;
    }

    public synchronized void override(String name, Change change) throws IOException {
        ServerDefinition own = created.get(name);
        if (own != null) {
            created.put(name, change.applyTo(own));
        } else {
            overrides.merge(name, change, Change::merge);
        }
        save();
    }

    public synchronized void forgetOverridesExcept(Set<String> names) throws IOException {
        if (overrides.keySet().retainAll(names)) {
            save();
        }
    }

    private void save() throws IOException {
        Files.createDirectories(file.getParent());
        Path temp = file.resolveSibling(file.getFileName() + ".tmp");
        JSON.writeValue(temp.toFile(), new Contents(created, overrides));
        Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }
}
