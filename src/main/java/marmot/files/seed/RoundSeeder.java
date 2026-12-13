package marmot.files.seed;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.random.RandomGenerator;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import marmot.files.copy.TreeCopier;
import marmot.files.path.PathGuard;
import marmot.files.path.ServerPaths;
import marmot.files.run.RunDirectories;

public final class RoundSeeder {
    private static final Logger LOGGER = LoggerFactory.getLogger(RoundSeeder.class);

    public static final String MAP_MARKER = ".marmot-map";

    private final ServerPaths paths;
    private final TreeCopier copier;
    private final RunDirectories runs;
    private final RandomGenerator random;
    private final Map<String, Map<String, Integer>> reserved = new HashMap<>();

    public RoundSeeder(ServerPaths paths, TreeCopier copier, RunDirectories runs, RandomGenerator random) {
        this.paths = paths;
        this.copier = copier;
        this.runs = runs;
        this.random = random;
    }

    public void seed(
            String containerName,
            String template,
            List<String> layers,
            List<String> maps,
            String mapMode,
            boolean needsFiles)
            throws IOException, InterruptedException {
        Path target = paths.dataPath(containerName, template);
        if (Files.exists(target)) {
            return;
        }
        List<Path> layerPaths = new ArrayList<>();
        for (String layer : layers) {
            Path layerPath = paths.templatePath(layer);
            if (!PathGuard.hasFiles(layerPath)) {
                throw new IOException("Layer '" + layer + "' of template '" + template + "' has no files on this node. "
                        + "Put them in " + layerPath + ".");
            }
            layerPaths.add(layerPath);
        }
        String map = reserveMap(template, maps, mapMode);
        try {
            seedWith(containerName, template, needsFiles, target, layerPaths, map);
        } finally {
            release(template, map);
        }
    }

    private void seedWith(
            String containerName,
            String template,
            boolean needsFiles,
            Path target,
            List<Path> layerPaths,
            @Nullable String map)
            throws IOException, InterruptedException {
        Path mapPath = null;
        if (map != null) {
            mapPath = paths.templatePath(map);
            if (!PathGuard.hasFiles(mapPath)) {
                throw new IOException("Map '" + map + "' of template '" + template + "' has no files on this node. "
                        + "Put them in " + mapPath + ".");
            }
        }
        Path source = paths.templatePath(template);
        boolean templateHasFiles = PathGuard.hasFiles(source);
        boolean hasFiles = templateHasFiles || !layerPaths.isEmpty() || mapPath != null;
        if (!hasFiles && needsFiles) {
            throw new IOException("Template '" + template + "' has no server.jar on this node. Put its files in "
                    + source + ". " + containerName
                    + " starts by itself once they are there.");
        }

        Files.createDirectories(runs.root());
        List<Path> sources = new ArrayList<>(layerPaths);
        if (templateHasFiles) {
            sources.add(source);
        }
        if (mapPath != null) {
            sources.add(mapPath);
        }
        runs.requireFreeSpace(containerName, sources);
        Path staging = target.resolveSibling(containerName + RunDirectories.STAGING_SUFFIX);
        runs.deleteRecursively(staging);
        try {
            Files.createDirectories(staging);
            for (Path layerPath : layerPaths) {
                copier.copyTree(layerPath, staging);
            }
            if (PathGuard.hasFiles(source)) {
                copier.copyTree(source, staging);
            }
            if (mapPath != null && map != null) {
                copier.copyTree(mapPath, staging);
                Files.writeString(staging.resolve(MAP_MARKER), map, StandardCharsets.UTF_8);
            }
            TreeCopier.giveToContainerUser(staging);
            Files.move(staging, target, StandardCopyOption.ATOMIC_MOVE);
            LOGGER.info(
                    hasFiles
                            ? "seeded {} from template {}"
                            : "started {} with a fresh world - template {} has no files",
                    containerName,
                    template);
            if (map != null) {
                LOGGER.info("{} plays on map {}", containerName, map);
            }
        } finally {
            runs.deleteRecursively(staging);
        }
    }

    synchronized @Nullable String reserveMap(String template, List<String> maps, String mapMode) throws IOException {
        Map<String, Integer> inUse = mapsInUse(template);
        reserved.getOrDefault(template, Map.of()).forEach((map, count) -> inUse.merge(map, count, Integer::sum));
        String map = MapPicker.pick(maps, mapMode, inUse, random);
        if (map != null) {
            reserved.computeIfAbsent(template, key -> new HashMap<>()).merge(map, 1, Integer::sum);
        }
        return map;
    }

    synchronized void release(String template, @Nullable String map) {
        if (map == null) {
            return;
        }
        Map<String, Integer> counts = reserved.get(template);
        if (counts == null) {
            return;
        }
        counts.computeIfPresent(map, (key, count) -> count > 1 ? count - 1 : null);
        if (counts.isEmpty()) {
            reserved.remove(template);
        }
    }

    public Map<String, Integer> mapsInUse(String template) throws IOException {
        Path root = runs.root();
        Map<String, Integer> counts = new HashMap<>();
        if (!Files.isDirectory(root)) {
            return counts;
        }
        String prefix = template + "-";
        try (Stream<Path> entries = Files.list(root)) {
            for (Path dir : entries.toList()) {
                String name = dir.getFileName().toString();
                Path marker = dir.resolve(MAP_MARKER);
                if (!name.startsWith(prefix)
                        || name.endsWith(RunDirectories.STAGING_SUFFIX)
                        || !Files.isRegularFile(marker)) {
                    continue;
                }
                counts.merge(Files.readString(marker, StandardCharsets.UTF_8).strip(), 1, Integer::sum);
            }
        }
        return counts;
    }
}
