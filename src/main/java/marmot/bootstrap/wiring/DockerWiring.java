package marmot.bootstrap.wiring;

import java.io.IOException;
import java.net.InetAddress;
import java.nio.file.Path;
import java.time.Duration;
import marmot.adapter.docker.runtime.DockerApiRuntime;
import marmot.adapter.docker.runtime.DockerCliRuntime;
import marmot.adapter.rcon.DefaultRconConnector;
import marmot.application.port.runtime.RconConnector;
import marmot.config.MarmotConfig;
import marmot.domain.server.Reach;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public record DockerWiring(DockerApiRuntime docker, RconConnector rcon) {
    private static final Logger LOGGER = LoggerFactory.getLogger(DockerWiring.class);

    private static final Duration RCON_TIMEOUT = Duration.ofSeconds(5);

    private static final Path CONTAINER_MARKER = Path.of("/.dockerenv");

    public static DockerWiring create(MarmotConfig config) throws IOException, InterruptedException {
        DockerCliRuntime cli =
                new DockerCliRuntime(config.operators(), config.limits(), config.imagePins(), config.network());
        cli.ensureNetwork();
        if (config.reach().throughNetwork(CONTAINER_MARKER)) {
            String self = InetAddress.getLocalHost().getHostName();
            cli.join(self);
            Reach.throughNetwork(true);
            LOGGER.info("reaching servers by name on the docker network {}", config.network());
        }
        DockerApiRuntime docker = new DockerApiRuntime(cli, DockerApiRuntime.DEFAULT_SOCKET);
        return new DockerWiring(docker, new DefaultRconConnector(RCON_TIMEOUT));
    }
}
