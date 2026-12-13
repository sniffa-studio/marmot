package marmot.config;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

public enum ReachMode {
    AUTO,
    HOST,
    NETWORK;

    static ReachMode parse(String value) {
        try {
            return valueOf(value.strip().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new ConfigException("reach must be auto, host or network, got " + value);
        }
    }

    public boolean throughNetwork(Path containerMarker) {
        return this == NETWORK || (this == AUTO && Files.exists(containerMarker));
    }
}
