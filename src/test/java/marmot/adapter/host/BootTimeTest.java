package marmot.adapter.host;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class BootTimeTest {
    @Test
    void readsTheBootTime(@TempDir Path root) throws Exception {
        Path stat = root.resolve("stat");
        Files.writeString(stat, "cpu  1 2 3\nbtime 1793400000\nprocesses 7\n");

        assertEquals(Instant.ofEpochSecond(1793400000L), BootTime.read(stat));
    }

    @Test
    void withoutOneNothingCountsAsStoppedBeforeTheBoot(@TempDir Path root) throws Exception {
        Path stat = root.resolve("stat");
        Files.writeString(stat, "cpu  1 2 3\n");

        assertEquals(Instant.EPOCH, BootTime.read(stat));
        assertEquals(Instant.EPOCH, BootTime.read(root.resolve("missing")));
    }
}
