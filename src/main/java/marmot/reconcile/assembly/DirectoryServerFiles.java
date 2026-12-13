package marmot.reconcile.assembly;

import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;
import marmot.application.port.storage.ServerFiles;
import marmot.domain.container.ContainerSpec;
import marmot.domain.server.DesiredServer;
import marmot.files.directory.ServerDirectories;
import marmot.reconcile.hook.ServerHook;

final class DirectoryServerFiles implements ServerFiles {
    private final ServerDirectories directories;
    private final List<ServerHook> hooks;
    private final Supplier<List<DesiredServer>> known;
    private final Consumer<Duration> onPrepared;

    DirectoryServerFiles(
            ServerDirectories directories,
            List<ServerHook> hooks,
            Supplier<List<DesiredServer>> known,
            Consumer<Duration> onPrepared) {
        this.directories = directories;
        this.hooks = List.copyOf(hooks);
        this.known = known;
        this.onPrepared = onPrepared;
    }

    @Override
    public void prepare(DesiredServer server) throws IOException, InterruptedException {
        long startedAt = System.nanoTime();
        directories.prepare(
                server.containerName(),
                server.template(),
                server.templateLayers(),
                server.templateMaps(),
                server.templateMapMode(),
                ContainerSpec.MINESTOM.equals(server.serverType()));
        directories.includeArtifacts(server.containerName(), server.template(), server.templateArtifacts());
        List<DesiredServer> servers = known.get();
        hooks.forEach(hook -> hook.beforeCreate(server, servers));
        onPrepared.accept(Duration.ofNanos(System.nanoTime() - startedAt));
    }

    @Override
    public void discard(DesiredServer server) throws IOException {
        directories.discard(server.containerName(), server.template());
    }

    @Override
    public void whileRunning(DesiredServer server) {
        hooks.forEach(hook -> hook.whileRunning(server));
    }

    @Override
    public List<String> orphanRunDirectories(Set<String> wanted) throws IOException {
        return directories.orphans(wanted);
    }

    @Override
    public void discardRunDirectory(String containerName) throws IOException {
        directories.discardRunDirectory(containerName);
    }
}
