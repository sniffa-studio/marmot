package marmot.config;

import java.nio.file.Path;
import org.jspecify.annotations.Nullable;

public record ApiSettings(String host, int port, @Nullable Path tokenFile) {
    public static final int DEFAULT_PORT = 8742;

    public static ApiSettings parse(@Nullable String listen, @Nullable Path tokenFile) {
        String value = listen == null || listen.isBlank() ? "127.0.0.1:" + DEFAULT_PORT : listen.strip();
        int colon = value.lastIndexOf(':');
        if (colon < 0) {
            return new ApiSettings(value, DEFAULT_PORT, tokenFile);
        }
        String host = value.substring(0, colon);
        try {
            int port = Integer.parseInt(value.substring(colon + 1));
            if (port < 0 || port > 65535) {
                throw new ConfigException("api.listen port out of range: " + value);
            }
            return new ApiSettings(host.isBlank() ? "0.0.0.0" : host, port, tokenFile);
        } catch (NumberFormatException e) {
            throw new ConfigException("api.listen must look like 127.0.0.1:8742, got " + value);
        }
    }

    public boolean loopbackOnly() {
        return host.equals("127.0.0.1") || host.equals("localhost") || host.equals("::1");
    }
}
