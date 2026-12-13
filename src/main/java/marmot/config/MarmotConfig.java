package marmot.config;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;
import marmot.domain.container.ImagePins;
import marmot.domain.container.ResourceLimits;
import org.jspecify.annotations.Nullable;

public record MarmotConfig(
        String node,
        Path dataDir,
        String network,
        int syncIntervalSeconds,
        ApiSettings api,
        ResourceLimits limits,
        boolean linkTemplateJars,
        boolean pruneImages,
        ReachMode reach,
        ImagePins imagePins,
        List<ServerOperator> operators,
        Map<String, ServerDefinition> servers,
        Map<String, TemplateDefinition> templates,
        Duration sleepAfter,
        @Nullable Path source) {

    public static final Path DEFAULT_FILE = Path.of("/etc/marmot/marmot.yml");

    public static final Path DEFAULT_DATA_DIR = Path.of("/var/lib/marmot");

    public static final String DEFAULT_NETWORK = "marmot";

    public MarmotConfig {
        operators = List.copyOf(operators);
        servers = Collections.unmodifiableMap(new LinkedHashMap<>(servers));
        templates = Collections.unmodifiableMap(new LinkedHashMap<>(templates));
    }

    static final ObjectMapper YAML = new ObjectMapper(new YAMLFactory())
            .setPropertyNamingStrategy(PropertyNamingStrategies.KEBAB_CASE)
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);

    record Limits(
            @Nullable Double templateCpus,
            @Nullable Double staticCpus,
            @Nullable Integer defaultMemoryMb,
            @Nullable Integer pids) {}

    record Api(@Nullable String listen, @Nullable String tokenFile) {}

    record File(
            @Nullable String node,
            @Nullable String dataDir,
            @Nullable String network,
            @Nullable Integer syncIntervalSeconds,
            @Nullable Api api,
            @Nullable Limits limits,
            @Nullable Boolean linkTemplateJars,
            @Nullable Boolean pruneImages,
            @Nullable String reach,
            @Nullable JsonNode imagePins,
            @Nullable List<ServerOperator> operators,
            @Nullable Map<String, ServerDefinition> servers,
            @Nullable Map<String, TemplateDefinition> templates,
            @Nullable String sleepAfter) {}

    public static MarmotConfig load() {
        return load(System::getenv);
    }

    public static MarmotConfig load(UnaryOperator<@Nullable String> env) {
        String configured = env.apply("MARMOT_CONFIG");
        Path path = configured == null || configured.isBlank() ? DEFAULT_FILE : Path.of(configured);
        return load(path, env);
    }

    public static MarmotConfig load(Path path, UnaryOperator<@Nullable String> env) {
        File file = Files.isRegularFile(path) ? read(path) : null;
        if (file == null && env.apply("MARMOT_CONFIG") != null) {
            throw new ConfigException("MARMOT_CONFIG points at " + path + ", which is not a file");
        }
        return from(file == null ? empty() : file, file == null ? null : path, env);
    }

    public static MarmotConfig parse(String yaml) {
        try {
            File file = yaml.isBlank() ? null : YAML.readValue(yaml, File.class);
            return from(file == null ? empty() : file, null, name -> null);
        } catch (IOException e) {
            throw new ConfigException("could not read the configuration: " + e.getMessage(), e);
        }
    }

    private static File read(Path path) {
        try {
            String content = Files.readString(path);
            File file = content.isBlank() ? null : YAML.readValue(content, File.class);
            return file == null ? empty() : file;
        } catch (IOException e) {
            throw new ConfigException("could not read " + path + ": " + e.getMessage(), e);
        }
    }

    private static File empty() {
        return new File(null, null, null, null, null, null, null, null, null, null, null, null, null, null);
    }

    private static MarmotConfig from(File file, @Nullable Path source, UnaryOperator<@Nullable String> env) {
        Api api = file.api() == null ? new Api(null, null) : file.api();
        Limits limits = file.limits() == null ? new Limits(null, null, null, null) : file.limits();
        String tokenFile = optional(env.apply("MARMOT_API_TOKEN_FILE"), api.tokenFile());
        MarmotConfig config = new MarmotConfig(
                pick(env.apply("MARMOT_NODE"), file.node(), "node-1"),
                Path.of(pick(env.apply("MARMOT_DATA_DIR"), file.dataDir(), DEFAULT_DATA_DIR.toString())),
                pick(env.apply("MARMOT_NETWORK"), file.network(), DEFAULT_NETWORK),
                file.syncIntervalSeconds() == null ? 15 : file.syncIntervalSeconds(),
                ApiSettings.parse(
                        optional(env.apply("MARMOT_API_LISTEN"), api.listen()),
                        tokenFile == null ? null : Path.of(tokenFile)),
                new ResourceLimits(
                        orDefault(limits.templateCpus(), 2.0),
                        orDefault(limits.staticCpus(), 4.0),
                        limits.defaultMemoryMb() == null ? 2048 : limits.defaultMemoryMb(),
                        limits.pids() == null ? 4096 : limits.pids(),
                        Runtime.getRuntime().availableProcessors()),
                file.linkTemplateJars() == null || file.linkTemplateJars(),
                Boolean.TRUE.equals(file.pruneImages()),
                ReachMode.parse(pick(env.apply("MARMOT_REACH"), file.reach(), "auto")),
                imagePins(file.imagePins()),
                file.operators() == null ? List.of() : file.operators(),
                file.servers() == null ? Map.of() : file.servers(),
                file.templates() == null ? Map.of() : file.templates(),
                SleepAfter.parse(file.sleepAfter()),
                source);
        ConfigValidation.check(config);
        return config;
    }

    private static ImagePins imagePins(@Nullable JsonNode node) {
        if (node == null || node.isNull()) {
            return ImagePins.DEFAULT;
        }
        if (node.isTextual()) {
            return ImagePins.parse(node.asText());
        }
        if (!node.isObject()) {
            throw new ConfigException("image-pins must be a map of image to tag, or off");
        }
        Map<String, String> tags = new LinkedHashMap<>();
        node.properties().forEach(entry -> tags.put(entry.getKey(), entry.getValue().asText()));
        return new ImagePins(tags);
    }

    private static double orDefault(@Nullable Double value, double fallback) {
        return value == null ? fallback : Math.max(0, value);
    }

    private static String pick(@Nullable String override, @Nullable String fromFile, String fallback) {
        if (override != null && !override.isBlank()) {
            return override.strip();
        }
        if (fromFile != null && !fromFile.isBlank()) {
            return fromFile.strip();
        }
        return fallback;
    }

    private static @Nullable String optional(@Nullable String override, @Nullable String fromFile) {
        if (override != null && !override.isBlank()) {
            return override.strip();
        }
        return fromFile == null || fromFile.isBlank() ? null : fromFile.strip();
    }

    public Duration sleepAfterOf(ServerDefinition server) {
        return SleepAfter.effective(
                server, server.template() == null ? null : templates.get(server.template()), sleepAfter);
    }

    public Path serversDir() {
        return dataDir.resolve("servers");
    }

    public Path runDir() {
        return dataDir.resolve("run");
    }

    public Path templatesDir() {
        return dataDir.resolve("templates");
    }

    public Path artifactsDir() {
        return dataDir.resolve("artifacts");
    }

    public Path paperCacheDir() {
        return dataDir.resolve("cache").resolve("paper");
    }

    public Path serverCacheDir() {
        return dataDir.resolve("cache").resolve("server");
    }

    public Path stateDir() {
        return dataDir.resolve("state");
    }
}
