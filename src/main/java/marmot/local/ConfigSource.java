package marmot.local;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.function.Function;
import marmot.config.ConfigException;
import marmot.config.MarmotConfig;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class ConfigSource {
    private static final Logger LOGGER = LoggerFactory.getLogger(ConfigSource.class);

    private final @Nullable Path file;
    private final Function<Path, MarmotConfig> loader;
    private volatile MarmotConfig current;
    private @Nullable FileTime seen;

    public ConfigSource(MarmotConfig initial, Function<Path, MarmotConfig> loader) {
        this.current = initial;
        this.file = initial.source();
        this.loader = loader;
        this.seen = modified();
    }

    public static ConfigSource fixed(MarmotConfig config) {
        return new ConfigSource(config, path -> config);
    }

    public MarmotConfig current() {
        return current;
    }

    public synchronized boolean reloadIfChanged() {
        if (file == null) {
            return false;
        }
        FileTime now = modified();
        if (now == null || now.equals(seen)) {
            return false;
        }
        seen = now;
        try {
            MarmotConfig fresh = loader.apply(file);
            if (!fresh.dataDir().equals(current.dataDir())
                    || !fresh.network().equals(current.network())
                    || !fresh.api().equals(current.api())) {
                LOGGER.warn("{} changed data-dir, network or api - those apply after a restart of marmot", file);
            }
            current = fresh;
            LOGGER.info("{} changed, {} server(s) defined there now", file, fresh.servers().size());
            return true;
        } catch (ConfigException e) {
            LOGGER.error("{} changed but is not valid, keeping the last good version: {}", file, e.getMessage());
            return false;
        }
    }

    private @Nullable FileTime modified() {
        if (file == null) {
            return null;
        }
        try {
            return Files.getLastModifiedTime(file);
        } catch (IOException e) {
            return null;
        }
    }
}
