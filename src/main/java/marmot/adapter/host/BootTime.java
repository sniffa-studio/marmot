package marmot.adapter.host;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class BootTime {
    private static final Logger LOGGER = LoggerFactory.getLogger(BootTime.class);
    private static final Path PROC_STAT = Path.of("/proc/stat");
    private static final String FIELD = "btime ";

    private BootTime() {}

    public static Instant read() {
        return read(PROC_STAT);
    }

    static Instant read(Path stat) {
        try {
            for (String line : Files.readAllLines(stat)) {
                if (line.startsWith(FIELD)) {
                    return Instant.ofEpochSecond(
                            Long.parseLong(line.substring(FIELD.length()).trim()));
                }
            }
        } catch (IOException | NumberFormatException e) {
            LOGGER.warn("could not read the boot time from {}", stat, e);
            return Instant.EPOCH;
        }
        LOGGER.warn("{} does not name a boot time", stat);
        return Instant.EPOCH;
    }
}
