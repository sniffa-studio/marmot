package marmot.velocity;

import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.connection.DisconnectEvent;
import com.velocitypowered.api.event.player.PlayerChooseInitialServerEvent;
import com.velocitypowered.api.event.player.ServerPreConnectEvent;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.proxy.server.RegisteredServer;
import java.util.Optional;
import org.slf4j.Logger;

final class Routing {
    private final ProxyServer proxy;
    private final Logger logger;
    private final Settings settings;
    private final Directory directory;
    private final Holds holds;
    private final Waker waker;
    private final Texts texts;

    Routing(ProxyServer proxy, Logger logger, Settings settings, Directory directory, Holds holds, Waker waker,
            Texts texts) {
        this.proxy = proxy;
        this.logger = logger;
        this.settings = settings;
        this.directory = directory;
        this.holds = holds;
        this.waker = waker;
        this.texts = texts;
    }

    @Subscribe
    void onChooseInitial(PlayerChooseInitialServerEvent event) {
        Optional<RegisteredServer> initial = event.getInitialServer();
        if (initial.isEmpty()) {
            return;
        }
        Player player = event.getPlayer();
        String name = initial.get().getServerInfo().getName();
        Optional<String> target = resolve(player, name);
        if (target.isEmpty()) {
            return;
        }
        if (directory.ready(target.get())) {
            proxy.getServer(target.get()).ifPresent(event::setInitialServer);
            return;
        }
        waker.wakeIfAsleep(player, target.get());
        Optional<RegisteredServer> holdOn = holdOnFor(target.get());
        if (holdOn.isPresent()) {
            event.setInitialServer(holdOn.get());
            holds.hold(player, target.get());
            return;
        }
        logger.info("{} wants {}, which is starting and there is no hold-on server", player.getUsername(),
                target.get());
        player.disconnect(texts.rejoin(target.get()));
    }

    @Subscribe
    void onPreConnect(ServerPreConnectEvent event) {
        if (!event.getResult().isAllowed() || event.getResult().getServer().isEmpty()) {
            return;
        }
        Player player = event.getPlayer();
        if (player.getCurrentServer().isEmpty()) {
            return;
        }
        String name = event.getResult().getServer().get().getServerInfo().getName();
        Optional<String> target = resolve(player, name);
        if (target.isEmpty()) {
            event.setResult(ServerPreConnectEvent.ServerResult.denied());
            return;
        }
        if (directory.ready(target.get())) {
            if (!target.get().equals(name)) {
                proxy.getServer(target.get())
                        .ifPresent(server -> event.setResult(ServerPreConnectEvent.ServerResult.allowed(server)));
            }
            return;
        }
        event.setResult(ServerPreConnectEvent.ServerResult.denied());
        waker.wakeIfAsleep(player, target.get());
        holds.hold(player, target.get());
    }

    @Subscribe
    void onDisconnect(DisconnectEvent event) {
        holds.forget(event.getPlayer().getUniqueId());
    }

    private Optional<String> resolve(Player player, String name) {
        Optional<String> group = directory.groupOf(name);
        if (group.isEmpty()) {
            return Optional.of(name);
        }
        Optional<GroupChoice> choice = directory.pick(group.get());
        if (choice.isEmpty()) {
            player.sendMessage(texts.full(name));
            return Optional.empty();
        }
        return Optional.of(choice.get().server());
    }

    private Optional<RegisteredServer> holdOnFor(String target) {
        String holdOn = settings.holdOn();
        if (holdOn == null || holdOn.equals(target)) {
            return Optional.empty();
        }
        Optional<String> resolved = directory.groupOf(holdOn).flatMap(directory::pick)
                .filter(choice -> choice.kind() == GroupChoice.Kind.CONNECT)
                .map(GroupChoice::server)
                .or(() -> Optional.of(holdOn))
                .filter(directory::ready);
        return resolved.flatMap(proxy::getServer);
    }
}
