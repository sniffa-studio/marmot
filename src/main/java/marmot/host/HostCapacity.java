package marmot.host;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class HostCapacity {

    private static final Logger LOGGER = LoggerFactory.getLogger(HostCapacity.class);
    private static final Path MEMINFO = Path.of("/proc/meminfo");
    private static final Path STAT = Path.of("/proc/stat");
    private static final long KB_PER_MB = 1024;

    private final Path diskPath;
    private final Path statPath;
    private long lastBusy = -1;
    private long lastTotal = -1;

    public HostCapacity(Path diskPath) {
        this(diskPath, STAT);
    }

    HostCapacity(Path diskPath, Path statPath) {
        this.diskPath = diskPath;
        this.statPath = statPath;
    }

    public synchronized Snapshot read() {
        long[] disk = readDisk();
        long[] memory = readMemory();
        return new Snapshot(disk[0], disk[1], memory[0], memory[1], readCpuPercent());
    }

    private double readCpuPercent() {
        long[] times;
        try {
            times = cpuTimes(Files.readAllLines(statPath));
        } catch (IOException | RuntimeException e) {
            LOGGER.debug("could not read {}", statPath, e);
            return -1;
        }
        if (times == null) {
            return -1;
        }
        long busy = times[0];
        long total = times[1];
        double percent = -1;
        if (lastTotal >= 0 && total > lastTotal) {
            percent = Math.max(0, Math.min(100, (busy - lastBusy) * 100.0 / (total - lastTotal)));
        }
        lastBusy = busy;
        lastTotal = total;
        return percent;
    }

    static long[] cpuTimes(List<String> stat) {
        for (String line : stat) {
            if (!line.startsWith("cpu ")) {
                continue;
            }
            String[] parts = line.trim().split("\\s+");
            long total = 0;
            long idle = 0;
            for (int i = 1; i < parts.length && i <= 8; i++) {
                long value = Long.parseLong(parts[i]);
                total += value;
                if (i == 4 || i == 5) {
                    idle += value;
                }
            }
            return new long[] {total - idle, total};
        }
        return null;
    }

    private long[] readDisk() {
        try {
            var store = Files.getFileStore(diskPath);

            return new long[] {store.getUsableSpace() / (1024 * 1024), store.getTotalSpace() / (1024 * 1024)};
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("could not read disk capacity for {}", diskPath, e);
            return new long[] {0, 0};
        }
    }

    private long[] readMemory() {
        try {
            long available = 0;
            long total = 0;
            List<String> lines = Files.readAllLines(MEMINFO);
            for (String line : lines) {
                if (line.startsWith("MemAvailable:")) {
                    available = parseKb(line);
                } else if (line.startsWith("MemTotal:")) {
                    total = parseKb(line);
                }
            }
            return new long[] {available / KB_PER_MB, total / KB_PER_MB};
        } catch (IOException | RuntimeException e) {

            LOGGER.debug("could not read {}", MEMINFO, e);
            return new long[] {0, 0};
        }
    }

    private static long parseKb(String line) {
        String[] parts = line.split("\\s+");
        return parts.length < 2 ? 0 : Long.parseLong(parts[1]);
    }

    public record Snapshot(
            long freeDiskMb, long totalDiskMb, long availableMemoryMb, long totalMemoryMb, double cpuPercent) {

        public Snapshot(long freeDiskMb, long totalDiskMb, long availableMemoryMb, long totalMemoryMb) {
            this(freeDiskMb, totalDiskMb, availableMemoryMb, totalMemoryMb, -1);
        }
    }
}
