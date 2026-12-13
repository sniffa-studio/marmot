package marmot.velocity;

import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.proxy.server.RegisteredServer;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import net.kyori.adventure.text.Component;
import org.slf4j.Logger;

final class Holds {
    private final ProxyServer proxy;
    private final Logger logger;
    private final Settings settings;
    private final Directory directory;
    private final Texts texts;
    private final Clock clock;
    private final Map<UUID, Hold> holds = new ConcurrentHashMap<>();
    private final Set<String> pinging = ConcurrentHashMap.newKeySet();

    Holds(ProxyServer proxy, Logger logger, Settings settings, Directory directory, Texts texts, Clock clock) {
        this.proxy = proxy;
        this.logger = logger;
        this.settings = settings;
        this.directory = directory;
        this.texts = texts;
        this.clock = clock;
    }

    void hold(Player player, String target) {
        Hold previous = holds.put(player.getUniqueId(),
                new Hold(player.getUniqueId(), target, clock.instant(), settings.wakeTimeout()));
        if (previous == null || !previous.target().equals(target)) {
            logger.info("holding {} until {} is up", player.getUsername(), target);
        }
        player.sendActionBar(texts.starting(target, settings.wakeTimeout().toSeconds()));
    }

    void forget(UUID player) {
        holds.remove(player);
    }

    boolean holding(UUID player) {
        return holds.containsKey(player);
    }

    void tick() {
        Instant now = clock.instant();
        for (Hold hold : java.util.List.copyOf(holds.values())) {
            Optional<Player> player = proxy.getPlayer(hold.player());
            if (player.isEmpty()) {
                holds.remove(hold.player());
                continue;
            }
            Hold.Step step = hold.step(now, directory.ready(hold.target()));
            switch (step) {
                case CONNECT -> connect(player.get(), hold);
                case GIVE_UP -> {
                    holds.remove(hold.player());
                    logger.info("gave up waiting for {} for {}", hold.target(), player.get().getUsername());
                    player.get().sendMessage(texts.gaveUp(hold.target()));
                }
                case WAIT -> {
                    player.get().sendActionBar(texts.starting(hold.target(), hold.secondsLeft(now)));
                    ping(hold.target());
                }
            }
        }
    }

    private void connect(Player player, Hold hold) {
        holds.remove(hold.player());
        Optional<RegisteredServer> server = proxy.getServer(hold.target());
        if (server.isEmpty()) {
            player.sendMessage(texts.gaveUp(hold.target()));
            return;
        }
        player.sendActionBar(Component.empty());
        logger.info("{} is up, sending {} over", hold.target(), player.getUsername());
        player.createConnectionRequest(server.get()).fireAndForget();
    }

    private void ping(String target) {
        if (!pinging.add(target)) {
            return;
        }
        Optional<RegisteredServer> server = proxy.getServer(target);
        if (server.isEmpty()) {
            pinging.remove(target);
            return;
        }
        var unused = server.get().ping().orTimeout(Duration.ofSeconds(2).toMillis(), TimeUnit.MILLISECONDS).whenComplete(
                (answer, error) -> {
                    pinging.remove(target);
                    if (error == null && answer != null) {
                        directory.pinged(target);
                    }
                });
    }
}
