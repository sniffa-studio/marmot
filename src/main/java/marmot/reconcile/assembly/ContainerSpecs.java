package marmot.reconcile.assembly;

import java.nio.file.Path;
import java.util.Optional;
import java.util.function.Function;
import marmot.application.port.runtime.SpecFactory;
import marmot.domain.container.ContainerSpec;
import marmot.domain.server.DesiredServer;
import marmot.files.directory.ServerDirectories;
import marmot.paper.PaperJars;

final class ContainerSpecs implements SpecFactory {
    private static final int MINECRAFT_CONTAINER_PORT = 25565;

    private static final int PROXY_CONTAINER_PORT = 25577;

    private final ServerDirectories directories;
    private final Function<String, Optional<Path>> paperJars;

    ContainerSpecs(ServerDirectories directories, Function<String, Optional<Path>> paperJars) {
        this.directories = directories;
        this.paperJars = paperJars;
    }

    ContainerSpec of(DesiredServer server) {
        int containerPort = server.proxy() ? PROXY_CONTAINER_PORT : MINECRAFT_CONTAINER_PORT;
        String dataDir = directories.dataDir(server.containerName(), server.template());
        ContainerSpec spec = new ContainerSpec(
                server.containerName(),
                server.image(),
                server.port(),
                containerPort,
                server.rconPort(),
                server.rconPassword(),
                server.serverType(),
                server.version(),
                server.proxy(),
                dataDir,
                server.memoryMb(),
                server.extraEnv(),
                server.template());
        return server.exposed() && !server.proxy() ? spec.exposedPublicly() : spec;
    }

    @Override
    public ContainerSpec forRun(DesiredServer server) {
        ContainerSpec spec = of(server);
        if (!spec.dynamic()
                || spec.proxy()
                || !ContainerSpec.PAPER.equalsIgnoreCase(spec.serverType())
                || !PaperJars.cacheable(spec.version())) {
            return spec;
        }
        return paperJars
                .apply(spec.version())
                .map(jar -> spec.withPaperJar(
                        jar.toString(),
                        PaperJars.aotCacheOf(jar).map(Path::toString).orElse("")))
                .orElse(spec);
    }

    @Override
    public String fingerprint(DesiredServer server) {
        return of(server).fingerprint();
    }
}
