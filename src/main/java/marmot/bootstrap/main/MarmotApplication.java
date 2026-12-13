package marmot.bootstrap.main;

import java.util.concurrent.CountDownLatch;
import marmot.config.ConfigException;
import marmot.config.MarmotConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class MarmotApplication {
    private static final Logger LOGGER = LoggerFactory.getLogger(MarmotApplication.class);

    private MarmotApplication() {}

    public static void main(String[] args) throws Exception {
        if (args.length > 0 && args[0].equals("health")) {
            System.exit(HealthProbe.check(MarmotConfig.load()) ? 0 : 1);
            return;
        }
        MarmotConfig config;
        String token;
        try {
            config = MarmotConfig.load();
            token = AgentWiring.token(config, System.getenv("MARMOT_API_TOKEN"));
        } catch (ConfigException e) {
            LOGGER.error("{}", e.getMessage());
            System.exit(2);
            return;
        }
        try {
            AgentWiring.start(config, token).installShutdownHook();
        } catch (ConfigException e) {
            LOGGER.error("{}", e.getMessage());
            System.exit(2);
            return;
        }
        LOGGER.info(
                "marmot started, node={}, data={}, network={}, {} server(s) in {}",
                config.node(),
                config.dataDir(),
                config.network(),
                config.servers().size(),
                config.source() == null ? "no configuration file" : config.source());
        try {
            new CountDownLatch(1).await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            LOGGER.info("interrupted, shutting down");
        }
    }
}
