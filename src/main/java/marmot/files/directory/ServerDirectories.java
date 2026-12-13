package marmot.files.directory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.stream.Stream;
import marmot.files.copy.TreeCopier;
import marmot.files.path.PathGuard;
import marmot.files.path.ServerPaths;
import marmot.files.run.RunDirectories;
import marmot.files.seed.ArtifactInclusion;
import marmot.files.seed.RoundSeeder;
import marmot.files.seed.StaticOverlay;

public final class ServerDirectories {
    public static final String DEFAULT_STATIC_ROOT = "/var/lib/marmot/servers";

    public static final String DEFAULT_RUN_ROOT = "/var/lib/marmot/run";

    public static final String DEFAULT_TEMPLATE_ROOT = "/var/lib/marmot/templates";

    public static final String DEFAULT_ARTIFACT_ROOT = "/var/lib/marmot/artifacts";

    public static final long DEFAULT_MIN_FREE_BYTES = 1024L * 1024 * 1024;

    public static final String MAP_MARKER = RoundSeeder.MAP_MARKER;

    public static final String FORBIDDEN_ROOTS_PROPERTY = PathGuard.FORBIDDEN_ROOTS_PROPERTY;

    private final ServerPaths paths;
    private final RunDirectories runs;
    private final RoundSeeder rounds;
    private final StaticOverlay overlay;
    private final ArtifactInclusion artifacts;

    public ServerDirectories(String staticRoot, String runRoot, String templateRoot) {
        this(staticRoot, runRoot, templateRoot, true);
    }

    public ServerDirectories(String staticRoot, String runRoot, String templateRoot, boolean linkJars) {
        this(staticRoot, runRoot, templateRoot, linkJars, DEFAULT_ARTIFACT_ROOT);
    }

    public ServerDirectories(
            String staticRoot, String runRoot, String templateRoot, boolean linkJars, String artifactRoot) {
        this(staticRoot, runRoot, templateRoot, linkJars, artifactRoot, DEFAULT_MIN_FREE_BYTES);
    }

    public ServerDirectories(
            String staticRoot,
            String runRoot,
            String templateRoot,
            boolean linkJars,
            String artifactRoot,
            long minFreeBytes) {
        this.paths = new ServerPaths(staticRoot, runRoot, templateRoot, artifactRoot);
        TreeCopier copier = new TreeCopier(linkJars);
        this.runs = new RunDirectories(paths, copier, minFreeBytes);
        this.rounds = new RoundSeeder(paths, copier, runs, new Random());
        this.overlay = new StaticOverlay(paths, copier, runs);
        this.artifacts = new ArtifactInclusion(paths);
    }

    public String staticRoot() {
        return paths.staticRoot();
    }

    public String dataDir(String containerName, String template) {
        return paths.dataDir(containerName, template);
    }

    public Path dataPath(String containerName, String template) {
        return paths.dataPath(containerName, template);
    }

    public Path templatePath(String template) {
        return paths.templatePath(template);
    }

    public static boolean isDynamic(String template) {
        return ServerPaths.isDynamic(template);
    }

    public void prepare(String containerName, String template, boolean needsFiles)
            throws IOException, InterruptedException {
        prepare(containerName, template, List.of(), needsFiles);
    }

    public void prepare(String containerName, String template, List<String> layers, boolean needsFiles)
            throws IOException, InterruptedException {
        prepare(containerName, template, layers, List.of(), "", needsFiles);
    }

    public void prepare(
            String containerName,
            String template,
            List<String> layers,
            List<String> maps,
            String mapMode,
            boolean needsFiles)
            throws IOException, InterruptedException {
        if (!isDynamic(template)) {
            overlay.overlay(containerName, layers);
            return;
        }
        rounds.seed(containerName, template, layers, maps, mapMode, needsFiles);
    }

    Map<String, Integer> mapsInUse(String template) throws IOException {
        return rounds.mapsInUse(template);
    }

    public void includeArtifacts(String containerName, String template, List<String> artifactNames)
            throws IOException, InterruptedException {
        artifacts.include(containerName, template, artifactNames);
    }

    public List<String> availableTemplates() {
        try (Stream<Path> entries = Files.list(paths.templateRootPath())) {
            return entries.filter(PathGuard::hasFiles)
                    .map(path -> path.getFileName().toString())
                    .filter(PathGuard::safe)
                    .sorted()
                    .toList();
        } catch (IOException e) {
            return List.of();
        }
    }

    public void discard(String containerName, String template) throws IOException {
        if (!isDynamic(template)) {
            return;
        }
        discardRunDirectory(containerName);
    }

    public void discardRunDirectory(String containerName) throws IOException {
        runs.discard(containerName);
    }

    public List<String> orphans(Set<String> desiredContainerNames) throws IOException {
        return runs.orphans(desiredContainerNames);
    }

    public static Path guarded(Path path) {
        return PathGuard.guarded(path);
    }
}
