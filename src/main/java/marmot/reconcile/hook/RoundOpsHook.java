package marmot.reconcile.hook;

import java.io.IOException;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import marmot.config.ServerOperator;
import marmot.domain.container.ContainerSpec;
import marmot.domain.server.DesiredServer;
import marmot.files.directory.ServerDirectories;
import marmot.files.server.OpsFile;

public final class RoundOpsHook implements ServerHook {
    private static final Logger LOGGER = LoggerFactory.getLogger(RoundOpsHook.class);

    private final List<ServerOperator> operators;
    private final ServerDirectories directories;

    public RoundOpsHook(List<ServerOperator> operators, ServerDirectories directories) {
        this.operators = List.copyOf(operators);
        this.directories = directories;
    }

    @Override
    public void beforeCreate(DesiredServer server, List<DesiredServer> knownServers) {
        if (server.proxy()
                || !ServerDirectories.isDynamic(server.template())
                || ContainerSpec.MINESTOM.equals(server.serverType())
                || !OpsFile.usable(operators)) {
            return;
        }
        try {
            OpsFile.write(directories.dataPath(server.containerName(), server.template()), operators);
        } catch (IOException e) {
            LOGGER.warn("could not write the operators of {}", server.containerName(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
