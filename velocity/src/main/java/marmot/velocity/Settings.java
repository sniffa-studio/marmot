package marmot.velocity;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

public record Settings(
        URI url,
        @Nullable String token,
        Duration pollInterval,
        AddressMode address,
        @Nullable String holdOn,
        Duration wakeTimeout,
        Map<String, String> groups,
        Messages messages) {

    public record Messages(String starting, String rejoin, String gaveUp, String refused, String full) {}

    static final String FILE = "config.yml";

    private static final Pattern DURATION = Pattern.compile("(\\d+)([smh])");

    public static Settings load(Path folder, UnaryOperator<@Nullable String> env) throws IOException {
        Path file = folder.resolve(FILE);
        if (!Files.exists(file)) {
            Files.createDirectories(folder);
            try (InputStream defaults = Objects.requireNonNull(
                    Settings.class.getResourceAsStream("/" + FILE), "default config.yml")) {
                Files.copy(defaults, file);
            }
        }
        return parse(Files.readString(file), folder, env);
    }

    @SuppressWarnings("unchecked")
    static Settings parse(String yaml, Path folder, UnaryOperator<@Nullable String> env) throws IOException {
        Object loaded = new Yaml(new SafeConstructor(new LoaderOptions())).load(yaml);
        Map<String, Object> root = loaded instanceof Map<?, ?> map ? (Map<String, Object>) map : Map.of();
        Map<String, Object> marmot = section(root, "marmot");
        Map<String, Object> messages = section(root, "messages");

        String url = Objects.requireNonNull(
                first(env.apply("MARMOT_URL"), text(marmot, "url"), "http://127.0.0.1:8742"));
        String token = first(env.apply("MARMOT_TOKEN"), text(marmot, "token"), null);
        if (token == null) {
            String tokenFile = text(marmot, "token-file");
            if (tokenFile != null && !tokenFile.isBlank()) {
                Path path = folder.resolve(tokenFile);
                if (Files.isRegularFile(path)) {
                    token = Files.readString(path).strip();
                }
            }
        }
        Map<String, String> groups = new LinkedHashMap<>();
        section(root, "groups").forEach((name, group) -> groups.put(name, String.valueOf(group)));
        String holdOn = text(root, "hold-on");
        return new Settings(
                URI.create(url.endsWith("/") ? url.substring(0, url.length() - 1) : url),
                token == null || token.isBlank() ? null : token,
                duration(text(root, "poll-interval"), Duration.ofSeconds(5)),
                AddressMode.parse(Objects.requireNonNull(first(text(root, "address"), null, "network"))),
                holdOn == null || holdOn.isBlank() ? null : holdOn.strip(),
                duration(text(root, "wake-timeout"), Duration.ofMinutes(3)),
                groups,
                new Messages(
                        message(messages, "starting",
                                "<gray><server> is starting, you will be moved over <dark_gray>(<seconds>s)"),
                        message(messages, "rejoin", "<yellow><server> is starting. Join again in a moment."),
                        message(messages, "gave-up", "<red><server> did not start in time."),
                        message(messages, "refused", "<red><server> could not be started."),
                        message(messages, "full", "<red>Every <server> server is busy right now.")));
    }

    static Duration duration(@Nullable String raw, Duration fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        String value = raw.strip().toLowerCase(Locale.ROOT);
        if (!value.matches("(\\d+[smh])+")) {
            throw new IllegalArgumentException("durations look like 5s, 3m or 1h, got " + raw);
        }
        Duration total = Duration.ZERO;
        Matcher matcher = DURATION.matcher(value);
        while (matcher.find()) {
            long amount = Long.parseLong(matcher.group(1));
            total = total.plus(switch (matcher.group(2)) {
                case "s" -> Duration.ofSeconds(amount);
                case "m" -> Duration.ofMinutes(amount);
                default -> Duration.ofHours(amount);
            });
        }
        if (total.isZero()) {
            throw new IllegalArgumentException("a duration of zero is not allowed here, got " + raw);
        }
        return total;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> section(Map<String, Object> root, String key) {
        Object value = root.get(key);
        return value instanceof Map<?, ?> map ? (Map<String, Object>) map : Map.of();
    }

    private static @Nullable String text(Map<String, Object> map, String key) {
        Object value = map.get(key);
        return value == null ? null : String.valueOf(value);
    }

    private static @Nullable String first(@Nullable String a, @Nullable String b, @Nullable String fallback) {
        if (a != null && !a.isBlank()) {
            return a.strip();
        }
        if (b != null && !b.isBlank()) {
            return b.strip();
        }
        return fallback;
    }

    private static String message(Map<String, Object> messages, String key, String fallback) {
        String value = text(messages, key);
        return value == null || value.isBlank() ? fallback : value;
    }
}
