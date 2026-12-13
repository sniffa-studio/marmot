package marmot.files.path;

import java.nio.file.Path;

public final class ServerPaths {
    private final String staticRoot;
    private final String runRoot;
    private final String templateRoot;
    private final String artifactRoot;

    public ServerPaths(String staticRoot, String runRoot, String templateRoot, String artifactRoot) {
        this.staticRoot = trimTrailingSlash(staticRoot);
        this.runRoot = trimTrailingSlash(runRoot);
        this.templateRoot = trimTrailingSlash(templateRoot);
        this.artifactRoot = trimTrailingSlash(artifactRoot);
    }

    public static boolean isDynamic(String template) {
        return template != null && !template.isBlank();
    }

    public String staticRoot() {
        return staticRoot;
    }

    public String runRoot() {
        return runRoot;
    }

    public Path runRootPath() {
        return PathGuard.guarded(Path.of(runRoot));
    }

    public Path templateRootPath() {
        return PathGuard.guarded(Path.of(templateRoot));
    }

    public String dataDir(String containerName, String template) {
        String name = PathGuard.requireSafe(containerName, "container name");
        return (isDynamic(template) ? runRoot : staticRoot) + "/" + name;
    }

    public Path dataPath(String containerName, String template) {
        return PathGuard.guarded(Path.of(dataDir(containerName, template)));
    }

    public Path templatePath(String template) {
        return PathGuard.guarded(Path.of(templateRoot, PathGuard.requireSafe(template, "template name")));
    }

    public Path artifactPath(String artifact) {
        return PathGuard.guarded(Path.of(artifactRoot, PathGuard.requireSafe(artifact, "artifact name")));
    }

    private static String trimTrailingSlash(String root) {
        return root.endsWith("/") ? root.substring(0, root.length() - 1) : root;
    }
}
