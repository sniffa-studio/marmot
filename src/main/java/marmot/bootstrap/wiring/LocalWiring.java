package marmot.bootstrap.wiring;

import java.io.IOException;
import java.time.Clock;
import marmot.backend.KnownServers;
import marmot.config.MarmotConfig;
import marmot.local.ConfigSource;
import marmot.local.LocalBackend;
import marmot.local.NodeSecret;
import marmot.local.ServerStore;

public record LocalWiring(LocalBackend backend, KnownServers known) {

    public static LocalWiring create(MarmotConfig config) throws IOException {
        byte[] secret = NodeSecret.loadOrCreate(config.stateDir().resolve("secret"));
        ServerStore store = new ServerStore(config.stateDir().resolve("servers.json"));
        ConfigSource source = new ConfigSource(config, path -> MarmotConfig.load(path, System::getenv));
        LocalBackend backend = new LocalBackend(source, store, secret, Clock.systemUTC());
        return new LocalWiring(backend, new KnownServers(backend, config.node()));
    }
}
