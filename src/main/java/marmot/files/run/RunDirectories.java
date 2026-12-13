package marmot.files.run;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import marmot.files.copy.TreeCopier;
import marmot.files.path.PathGuard;
import marmot.files.path.ServerPaths;

public final class RunDirectories {
    private static final Logger LOGGER = LoggerFactory.getLogger(RunDirectories.class);

    public static final String STAGING_SUFFIX = ".incoming";

    public static final String LAYER_STAGING_SUFFIX = ".layers";

    private final ServerPaths paths;
    private final TreeCopier copier;
    private final long minFreeBytes;

    public RunDirectories(ServerPaths paths, TreeCopier copier, long minFreeBytes) {
        this.paths = paths;
        this.copier = copier;
        this.minFreeBytes = Math.max(0, minFreeBytes);
    }

    public Path root() {
        return paths.runRootPath();
    }

    public Path layerStaging(String containerName) {
        return root().resolve(PathGuard.requireSafe(containerName, "container name") + LAYER_STAGING_SUFFIX);
    }

    public void discard(String containerName) throws IOException {
        String name = PathGuard.requireSafe(containerName, "container name");
        Path target = root().resolve(name);
        if (!Files.exists(target)) {
            return;
        }
        deleteRecursively(target);
        LOGGER.info("discarded the data directory of {}", containerName);
    }

    public List<String> orphans(Set<String> desiredContainerNames) throws IOException {
        Path root = root();
        if (!Files.isDirectory(root)) {
            return List.of();
        }
        try (Stream<Path> entries = Files.list(root)) {
            return entries.filter(Files::isDirectory)
                    .map(path -> path.getFileName().toString())
                    .filter(name -> !name.endsWith(STAGING_SUFFIX))
                    .filter(name -> !name.endsWith(LAYER_STAGING_SUFFIX))
                    .filter(name -> !desiredContainerNames.contains(name))
                    .sorted()
                    .toList();
        }
    }

    public void requireFreeSpace(String containerName, List<Path> sources) throws IOException {
        long needed = 0;
        for (Path source : sources) {
            needed = TreeCopier.saturatedAdd(needed, copier.copySize(source));
        }
        long required = TreeCopier.saturatedAdd(needed, minFreeBytes);
        long usable = Files.getFileStore(root()).getUsableSpace();
        if (usable < required) {
            throw new IOException("not enough disk space to seed " + containerName + " in " + paths.runRoot() + ": "
                    + megabytes(usable) + " MB free, " + megabytes(needed) + " MB to copy and "
                    + megabytes(minFreeBytes) + " MB kept free");
        }
    }

    public void deleteRecursively(Path path) throws IOException {
        if (!Files.exists(path)) {
            return;
        }
        requireUnderRoot(path);
        try (Stream<Path> tree = Files.walk(path)) {
            for (Path each : tree.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(each);
            }
        }
    }

    private void requireUnderRoot(Path path) {
        Path base = root().toAbsolutePath().normalize();
        Path resolved = path.toAbsolutePath().normalize();
        if (!resolved.startsWith(base) || resolved.equals(base)) {
            throw new IllegalArgumentException("refusing to delete outside the run root: " + path);
        }
    }

    private static long megabytes(long bytes) {
        return bytes / (1024 * 1024);
    }
}
