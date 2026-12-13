package marmot.host;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class HostCpuTest {

    @Test
    void readsBusyAndTotalFromTheCpuLine() {
        long[] times =
                HostCapacity.cpuTimes(List.of("cpu  100 0 50 800 50 0 0 0 0 0", "cpu0 50 0 25 400 25 0 0 0 0 0"));
        assertArrayEquals(new long[] {150, 1000}, times);
    }

    @Test
    void theFirstReadingIsUnknownAndTheNextIsTheShareOfBusyTime(@TempDir Path root) throws Exception {
        Path stat = root.resolve("stat");
        Files.writeString(stat, "cpu  100 0 50 800 50 0 0 0 0 0\n");
        HostCapacity capacity = new HostCapacity(root, stat);

        assertEquals(-1, capacity.read().cpuPercent());

        Files.writeString(stat, "cpu  400 0 50 1300 50 0 0 0 0 0\n");
        assertEquals(37.5, capacity.read().cpuPercent(), 0.001);
    }
}
