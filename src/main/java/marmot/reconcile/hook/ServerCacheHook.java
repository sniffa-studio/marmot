package marmot.reconcile.hook;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import marmot.domain.server.DesiredServer;
import marmot.files.directory.ServerDirectories;
import marmot.files.server.ServerCache;

public final class ServerCacheHook implements ServerHook {
    private static final Logger LOGGER = LoggerFactory.getLogger(ServerCacheHook.class);

    private final ServerCache cache;
    private final ServerDirectories directories;
    private final Function<DesiredServer, String> paperJarOf;
    private final Set<String> captured = ConcurrentHashMap.newKeySet();
    private final Map<String, String> keys = new ConcurrentHashMap<>();

    public ServerCacheHook(
            ServerCache cache, ServerDirectories directories, Function<DesiredServer, String> paperJarOf) {
        this.cache = cache;
        this.directories = directories;
        this.paperJarOf = paperJarOf;
    }

    @Override
    public void beforeCreate(DesiredServer server, List<DesiredServer> knownServers) {
        Optional<String> key = key(server);
        captured.remove(server.containerName());
        if (key.isEmpty()) {
            keys.remove(server.containerName());
            return;
        }
        keys.put(server.containerName(), key.get());
        try {
            int seeded = cache.seed(key.get(), directories.dataPath(server.containerName(), server.template()));
            if (seeded > 0) {
                LOGGER.info("gave {} {} cached server files", server.containerName(), seeded);
            }
        } catch (IOException e) {
            LOGGER.warn("could not give {} the cached server files", server.containerName(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @Override
    public void whileRunning(DesiredServer server) {
        if (captured.contains(server.containerName())) {
            return;
        }
        Optional<String> key =
                Optional.ofNullable(keys.get(server.containerName())).or(() -> key(server));
        if (key.isEmpty() || !captured.add(server.containerName())) {
            return;
        }
        try {
            int added = cache.capture(key.get(), directories.dataPath(server.containerName(), server.template()));
            if (added > 0) {
                LOGGER.info("kept {} server files of {} for the next rounds", added, server.containerName());
            }
        } catch (IOException e) {
            captured.remove(server.containerName());
            LOGGER.warn("could not keep the server files of {}", server.containerName(), e);
        }
    }

    private Optional<String> key(DesiredServer server) {
        if (server.proxy()
                || !ServerDirectories.isDynamic(server.template())
                || ServerCache.key(server.serverType(), server.version()).isEmpty()) {
            return Optional.empty();
        }
        return ServerCache.key(server.serverType(), server.version(), paperJarOf.apply(server));
    }
}
