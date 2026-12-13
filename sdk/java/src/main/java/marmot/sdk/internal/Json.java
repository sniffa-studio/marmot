package marmot.sdk.internal;

import java.math.BigDecimal;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import marmot.sdk.MarmotException;

public final class Json {
    private final String text;
    private int at;

    private Json(String text) {
        this.text = text;
    }

    public static Object parse(String text) {
        Json reader = new Json(text);
        reader.skipSpace();
        Object value = reader.value();
        reader.skipSpace();
        if (reader.at != text.length()) {
            throw reader.broken("unexpected text after the value");
        }
        return value;
    }

    public static String write(Object value) {
        StringBuilder out = new StringBuilder();
        write(value, out);
        return out.toString();
    }

    public static String path(String segment) {
        return URLEncoder.encode(segment, StandardCharsets.UTF_8).replace("+", "%20");
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> object(Object value, String what) {
        if (value instanceof Map<?, ?> map) {
            return (Map<String, Object>) map;
        }
        throw invalid(what + " should be a JSON object");
    }

    public static String asString(Object value, String what) {
        if (value instanceof String string) {
            return string;
        }
        throw invalid(what + " should be a string");
    }

    public static String string(Map<String, Object> json, String key, boolean required) {
        return map(json, key, required, value -> asString(value, key));
    }

    public static Instant instant(Map<String, Object> json, String key, boolean required) {
        return map(json, key, required, value -> {
            try {
                return Instant.parse(asString(value, key));
            } catch (DateTimeParseException e) {
                throw invalid(key + " is not a timestamp");
            }
        });
    }

    public static Integer integer(Map<String, Object> json, String key, boolean required) {
        return map(json, key, required, value -> number(value, key).intValueExact());
    }

    public static Long longValue(Map<String, Object> json, String key, boolean required) {
        return map(json, key, required, value -> number(value, key).longValueExact());
    }

    public static Double number(Map<String, Object> json, String key, boolean required) {
        return map(json, key, required, value -> number(value, key).doubleValue());
    }

    public static Boolean bool(Map<String, Object> json, String key, boolean required) {
        return map(json, key, required, value -> {
            if (value instanceof Boolean flag) {
                return flag;
            }
            throw invalid(key + " should be true or false");
        });
    }

    public static Map<String, String> stringMap(Map<String, Object> json, String key, boolean required) {
        return map(json, key, required, value -> {
            Map<String, String> result = new LinkedHashMap<>();
            object(value, key).forEach((name, item) -> result.put(name, asString(item, key + "." + name)));
            return Map.copyOf(result);
        });
    }

    public static <T> List<T> list(
            Map<String, Object> json, String key, boolean required, Function<Object, T> item) {
        return map(json, key, required, value -> {
            if (!(value instanceof List<?> items)) {
                throw invalid(key + " should be a list");
            }
            return items.stream().map(item).toList();
        });
    }

    public static <T> T map(Map<String, Object> json, String key, boolean required, Function<Object, T> read) {
        Object value = json.get(key);
        if (value == null) {
            if (required) {
                throw invalid("the answer is missing " + key);
            }
            return null;
        }
        return read.apply(value);
    }

    private static BigDecimal number(Object value, String key) {
        if (value instanceof BigDecimal number) {
            return number;
        }
        throw invalid(key + " should be a number");
    }

    private static MarmotException invalid(String message) {
        return new MarmotException(0, "unexpected answer from Marmot: " + message);
    }

    private static void write(Object value, StringBuilder out) {
        if (value == null) {
            out.append("null");
        } else if (value instanceof String string) {
            quote(string, out);
        } else if (value instanceof Boolean || value instanceof Number) {
            out.append(value);
        } else if (value instanceof Enum<?> constant) {
            quote(constant.toString(), out);
        } else if (value instanceof Map<?, ?> map) {
            out.append('{');
            boolean first = true;
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                if (!first) {
                    out.append(',');
                }
                first = false;
                quote(String.valueOf(entry.getKey()), out);
                out.append(':');
                write(entry.getValue(), out);
            }
            out.append('}');
        } else if (value instanceof Iterable<?> items) {
            out.append('[');
            boolean first = true;
            for (Object item : items) {
                if (!first) {
                    out.append(',');
                }
                first = false;
                write(item, out);
            }
            out.append(']');
        } else {
            throw new IllegalArgumentException("cannot write " + value.getClass() + " as JSON");
        }
    }

    private static void quote(String value, StringBuilder out) {
        out.append('"');
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if (c < 0x20) {
                        out.append(String.format("\\u%04x", (int) c));
                    } else {
                        out.append(c);
                    }
                }
            }
        }
        out.append('"');
    }

    private Object value() {
        if (at >= text.length()) {
            throw broken("the text ends too early");
        }
        char c = text.charAt(at);
        return switch (c) {
            case '{' -> objectValue();
            case '[' -> listValue();
            case '"' -> stringValue();
            case 't' -> literal("true", true);
            case 'f' -> literal("false", false);
            case 'n' -> literal("null", null);
            default -> numberValue();
        };
    }

    private Map<String, Object> objectValue() {
        Map<String, Object> result = new LinkedHashMap<>();
        at++;
        skipSpace();
        if (peek('}')) {
            at++;
            return result;
        }
        while (true) {
            skipSpace();
            String key = stringValue();
            skipSpace();
            expect(':');
            skipSpace();
            result.put(key, value());
            skipSpace();
            if (peek(',')) {
                at++;
                continue;
            }
            expect('}');
            return result;
        }
    }

    private List<Object> listValue() {
        List<Object> result = new ArrayList<>();
        at++;
        skipSpace();
        if (peek(']')) {
            at++;
            return result;
        }
        while (true) {
            skipSpace();
            result.add(value());
            skipSpace();
            if (peek(',')) {
                at++;
                continue;
            }
            expect(']');
            return result;
        }
    }

    private String stringValue() {
        expect('"');
        StringBuilder out = new StringBuilder();
        while (true) {
            if (at >= text.length()) {
                throw broken("a string is not closed");
            }
            char c = text.charAt(at++);
            if (c == '"') {
                return out.toString();
            }
            if (c != '\\') {
                out.append(c);
                continue;
            }
            if (at >= text.length()) {
                throw broken("a string is not closed");
            }
            char escaped = text.charAt(at++);
            switch (escaped) {
                case 'n' -> out.append('\n');
                case 't' -> out.append('\t');
                case 'r' -> out.append('\r');
                case 'b' -> out.append('\b');
                case 'f' -> out.append('\f');
                case 'u' -> {
                    if (at + 4 > text.length()) {
                        throw broken("a unicode escape is cut off");
                    }
                    out.append((char) Integer.parseInt(text.substring(at, at + 4), 16));
                    at += 4;
                }
                default -> out.append(escaped);
            }
        }
    }

    private BigDecimal numberValue() {
        int start = at;
        while (at < text.length() && "+-0123456789.eE".indexOf(text.charAt(at)) >= 0) {
            at++;
        }
        if (start == at) {
            throw broken("unexpected character '" + text.charAt(at) + "'");
        }
        try {
            return new BigDecimal(text.substring(start, at));
        } catch (NumberFormatException e) {
            throw broken("a number is not valid");
        }
    }

    private Object literal(String word, Object value) {
        if (!text.startsWith(word, at)) {
            throw broken("unexpected word");
        }
        at += word.length();
        return value;
    }

    private boolean peek(char c) {
        return at < text.length() && text.charAt(at) == c;
    }

    private void expect(char c) {
        if (!peek(c)) {
            throw broken("expected '" + c + "'");
        }
        at++;
    }

    private void skipSpace() {
        while (at < text.length() && Character.isWhitespace(text.charAt(at))) {
            at++;
        }
    }

    private MarmotException broken(String reason) {
        return invalid("not valid JSON at character " + at + ": " + reason);
    }
}
