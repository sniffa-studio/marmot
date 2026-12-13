package marmot.files.seed;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import marmot.files.copy.TreeCopier;
import marmot.files.path.PathGuard;
import marmot.files.path.ServerPaths;
import marmot.files.run.RunDirectories;

public final class StaticOverlay {
    private static final Logger LOGGER = LoggerFactory.getLogger(StaticOverlay.class);

    private final ServerPaths paths;
    private final TreeCopier copier;
    private final RunDirectories runs;

    public StaticOverlay(ServerPaths paths, TreeCopier copier, RunDirectories runs) {
        this.paths = paths;
        this.copier = copier;
        this.runs = runs;
    }

    public void overlay(String containerName, List<String> layers) throws IOException, InterruptedException {
        if (layers.isEmpty()) {
            return;
        }
        List<Path> layerPaths = new ArrayList<>();
        for (String layer : layers) {
            Path layerPath = paths.templatePath(layer);
            if (!PathGuard.hasFiles(layerPath)) {
                throw new IOException("Layer '" + layer + "' of " + containerName + " has no files on this node. "
                        + "Put them in " + layerPath + ".");
            }
            layerPaths.add(layerPath);
        }

        Path target = paths.dataPath(containerName, "");
        Files.createDirectories(target);
        Files.createDirectories(runs.root());
        runs.requireFreeSpace(containerName, layerPaths);
        Path staging = runs.layerStaging(containerName);
        runs.deleteRecursively(staging);
        try {
            Files.createDirectories(staging);
            for (Path layerPath : layerPaths) {
                copier.copyTree(layerPath, staging);
            }
            TreeCopier.giveToContainerUser(staging);
            copier.copyTree(staging, target, false);
            removeReplacedPlugins(staging.resolve("plugins"), target.resolve("plugins"), containerName);
            LOGGER.info("laid {} over {}", layers, containerName);
        } finally {
            runs.deleteRecursively(staging);
        }
    }

    private static void removeReplacedPlugins(Path layerPlugins, Path serverPlugins, String containerName)
            throws IOException {
        List<Path> layerJars = PluginJars.jarsIn(layerPlugins);
        if (layerJars.isEmpty()) {
            return;
        }
        Set<String> layerFiles = new HashSet<>();
        Set<String> layerNames = new HashSet<>();
        for (Path jar : layerJars) {
            layerFiles.add(jar.getFileName().toString());
            PluginJars.name(jar).ifPresent(layerNames::add);
        }
        for (Path jar : PluginJars.jarsIn(serverPlugins)) {
            if (layerFiles.contains(jar.getFileName().toString())) {
                continue;
            }
            Optional<String> name = PluginJars.name(jar);
            if (name.isPresent() && layerNames.contains(name.get())) {
                Files.deleteIfExists(jar);
                LOGGER.info(
                        "removed {} from {} - its layer brings a newer {}",
                        jar.getFileName(),
                        containerName,
                        name.get());
            }
        }
    }
}
