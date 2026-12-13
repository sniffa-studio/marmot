package marmot.config;

import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

public record TemplateDefinition(
        @Nullable String image,
        @Nullable String type,
        @Nullable String version,
        @Nullable Integer memoryMb,
        @Nullable Map<String, String> env,
        @Nullable Boolean rcon,
        @Nullable List<String> layers,
        @Nullable List<String> artifacts,
        @Nullable List<String> maps,
        @Nullable String mapMode,
        @Nullable String sleepAfter) {}
