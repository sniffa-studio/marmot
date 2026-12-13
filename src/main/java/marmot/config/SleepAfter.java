package marmot.config;

import java.time.Duration;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

public final class SleepAfter {
    private static final Pattern PART = Pattern.compile("(\\d+)([smh])");

    private static final Pattern WHOLE = Pattern.compile("(\\d+[smh])+");

    private SleepAfter() {}

    public static Duration parse(@Nullable String raw) {
        if (raw == null || raw.isBlank()) {
            return Duration.ZERO;
        }
        String value = raw.strip().toLowerCase(Locale.ROOT);
        if (value.equals("off") || value.equals("0")) {
            return Duration.ZERO;
        }
        if (!WHOLE.matcher(value).matches()) {
            throw new ConfigException("sleep-after must look like 45s, 10m or 1h30m, or be off, got " + raw);
        }
        Duration total = Duration.ZERO;
        Matcher matcher = PART.matcher(value);
        while (matcher.find()) {
            long amount = Long.parseLong(matcher.group(1));
            total = total.plus(switch (matcher.group(2)) {
                case "s" -> Duration.ofSeconds(amount);
                case "m" -> Duration.ofMinutes(amount);
                default -> Duration.ofHours(amount);
            });
        }
        return total;
    }

    public static Duration effective(
            ServerDefinition server, @Nullable TemplateDefinition template, Duration fallback) {
        if (server.sleepAfter() != null) {
            return parse(server.sleepAfter());
        }
        if (template != null && template.sleepAfter() != null) {
            return parse(template.sleepAfter());
        }
        return fallback;
    }
}
