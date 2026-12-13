package marmot.velocity;

import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.proxy.server.RegisteredServer;
import com.velocitypowered.api.proxy.server.ServerInfo;
import java.net.InetSocketAddress;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;

final class Directory {
    private static final Duration PINGED_READY_FOR = Duration.ofSeconds(15);

    private final ProxyServer proxy;
    private final Logger logger;
    private final Settings settings;
    private final Clock clock;
    private volatile List<Discovered> latest = List.of();
    private final Map<String, String> ours = new ConcurrentHashMap<>();
    private final Map<String, String> groups = new ConcurrentHashMap<>();
    private final Map<String, Instant> pingedReady = new ConcurrentHashMap<>();

    Directory(ProxyServer proxy, Logger logger, Settings settings, Clock clock) {
        this.proxy = proxy;
        this.logger = logger;
        this.settings = settings;
        this.clock = clock;
    }

    synchronized void update(List<Discovered> discovered) {
        latest = List.copyOf(discovered);
        RegistrationPlan plan = RegistrationPlan.of(
                Map.copyOf(ours),
                proxy.getConfiguration().getServers().keySet(),
                discovered,
                settings.groups(),
                settings.address());
        for (String name : plan.unregister()) {
            String address = ours.remove(name);
            proxy.getServer(name)
                    .filter(server -> address != null && matches(server.getServerInfo(), address))
                    .ifPresent(server -> proxy.unregisterServer(server.getServerInfo()));
            if (!plan.register().containsKey(name)) {
                logger.info("removed {}, marmot no longer has it", name);
            }
        }
        plan.register().forEach((name, address) -> {
            if (proxy.getServer(name).isPresent()) {
                logger.warn("not registering {} from marmot, the proxy already has a server with that name", name);
                return;
            }
            proxy.registerServer(new ServerInfo(name, parse(address)));
            ours.put(name, address);
            logger.info("registered {} at {}", name, address);
        });
        groups.clear();
        groups.putAll(plan.groups());
    }

    List<Discovered> servers() {
        return latest;
    }

    Optional<Discovered> find(String name) {
        return latest.stream().filter(server -> server.name().equals(name)).findFirst();
    }

    Optional<String> groupOf(String name) {
        return Optional.ofNullable(groups.get(name));
    }

    boolean ready(String name) {
        Instant pinged = pingedReady.get(name);
        if (pinged != null && clock.instant().isBefore(pinged.plus(PINGED_READY_FOR))) {
            return true;
        }
        return find(name).map(Discovered::ready).orElse(true);
    }

    void pinged(String name) {
        pingedReady.put(name, clock.instant());
    }

    Map<String, Integer> connected() {
        Map<String, Integer> counts = new HashMap<>();
        for (RegisteredServer server : proxy.getAllServers()) {
            counts.put(server.getServerInfo().getName(), server.getPlayersConnected().size());
        }
        return counts;
    }

    Optional<GroupChoice> pick(String group) {
        return GroupChoice.pick(group, latest, connected(), this::ready);
    }

    static InetSocketAddress parse(String address) {
        int colon = address.lastIndexOf(':');
        if (colon <= 0) {
            throw new IllegalArgumentException("not a host:port address: " + address);
        }
        return InetSocketAddress.createUnresolved(
                address.substring(0, colon), Integer.parseInt(address.substring(colon + 1)));
    }

    private static boolean matches(ServerInfo info, String address) {
        InetSocketAddress wanted = parse(address);
        return info.getAddress().getHostString().equals(wanted.getHostString())
                && info.getAddress().getPort() == wanted.getPort();
    }
}
