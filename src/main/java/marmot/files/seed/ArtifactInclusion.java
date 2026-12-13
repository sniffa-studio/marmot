package marmot.files.seed;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import marmot.adapter.docker.run.ContainerUser;
import marmot.files.copy.TreeCopier;
import marmot.files.path.ServerPaths;

public final class ArtifactInclusion {
    private static final Logger LOGGER = LoggerFactory.getLogger(ArtifactInclusion.class);

    private final ServerPaths paths;

    public ArtifactInclusion(ServerPaths paths) {
        this.paths = paths;
    }

    public void include(String containerName, String template, List<String> artifacts)
            throws IOException, InterruptedException {
        if (!ServerPaths.isDynamic(template) || artifacts.isEmpty()) {
            return;
        }
        Path plugins = paths.dataPath(containerName, template).resolve("plugins");
        for (String artifact : artifacts) {
            Path source = paths.artifactPath(artifact);
            Map<String, Path> newest = new HashMap<>();
            for (Path jar : PluginJars.jarsIn(source)) {
                Optional<String> name = PluginJars.name(jar);
                if (name.isEmpty()) {
                    LOGGER.info(
                            "skipping {} of artifact {} - it has no plugin.yml, or is still being copied",
                            jar.getFileName(),
                            artifact);
                    continue;
                }
                newest.merge(
                        name.get(),
                        jar,
                        (first, second) -> TreeCopier.size(second) > TreeCopier.size(first) ? second : first);
            }
            if (newest.isEmpty()) {
                LOGGER.warn(
                        "artifact {} has no plugin jar in {} - {} starts with the plugins its template has",
                        artifact,
                        source,
                        containerName);
                continue;
            }
            Files.createDirectories(plugins);
            for (Map.Entry<String, Path> entry : newest.entrySet()) {
                includeJar(entry.getValue(), entry.getKey(), plugins);
            }
            LOGGER.info("included {} from artifact {} in {}", newest.keySet(), artifact, containerName);
        }
    }

    private static void includeJar(Path jar, String pluginName, Path plugins) throws IOException, InterruptedException {
        String fileName = jar.getFileName().toString();
        for (Path existing : PluginJars.jarsIn(plugins)) {
            if (!existing.getFileName().toString().equals(fileName)
                    && PluginJars.name(existing).filter(pluginName::equals).isPresent()) {
                Files.deleteIfExists(existing);
            }
        }
        Path target = plugins.resolve(fileName);
        Path partial = plugins.resolve(fileName + ".marmot-copy");
        Files.copy(jar, partial, StandardCopyOption.REPLACE_EXISTING);
        Files.move(partial, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        if (!ContainerUser.chown(target, TreeCopier.COPY_TIMEOUT)) {
            LOGGER.warn("could not hand {} to {}", target, ContainerUser.UID_GID);
        }
    }
}
