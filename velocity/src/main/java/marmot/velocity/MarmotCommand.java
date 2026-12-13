package marmot.velocity;

import com.velocitypowered.api.command.SimpleCommand;
import java.io.IOException;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executor;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;

final class MarmotCommand implements SimpleCommand {
    static final String PERMISSION = "marmot.admin";

    private static final UUID CONSOLE = new UUID(0, 0);

    private final Directory directory;
    private final MarmotClient client;
    private final Executor async;

    MarmotCommand(Directory directory, MarmotClient client, Executor async) {
        this.directory = directory;
        this.client = client;
        this.async = async;
    }

    @Override
    public void execute(Invocation invocation) {
        String[] args = invocation.arguments();
        if (args.length == 2 && args[0].equalsIgnoreCase("wake")) {
            wake(invocation, args[1]);
            return;
        }
        if (args.length == 0 || (args.length == 1 && args[0].equalsIgnoreCase("list"))) {
            list(invocation);
            return;
        }
        invocation.source().sendMessage(Component.text("/marmot [list] | /marmot wake <server>", NamedTextColor.GRAY));
    }

    @Override
    public List<String> suggest(Invocation invocation) {
        String[] args = invocation.arguments();
        if (args.length <= 1) {
            return List.of("list", "wake");
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("wake")) {
            return directory.servers().stream()
                    .map(Discovered::name)
                    .filter(name -> name.startsWith(args[1]))
                    .toList();
        }
        return List.of();
    }

    @Override
    public boolean hasPermission(Invocation invocation) {
        return invocation.source().hasPermission(PERMISSION);
    }

    private void list(Invocation invocation) {
        List<Discovered> servers = directory.servers();
        if (servers.isEmpty()) {
            invocation.source().sendMessage(Component.text("Marmot reports no servers.", NamedTextColor.GRAY));
            return;
        }
        for (Discovered server : servers) {
            Component line = Component.text(server.name(), NamedTextColor.WHITE)
                    .append(Component.text("  " + server.state(), color(server)))
                    .append(Component.text("  " + server.players() + "/" + server.maxPlayers(), NamedTextColor.GRAY))
                    .append(Component.text(server.group() == null ? "" : "  group " + server.group(),
                            NamedTextColor.DARK_GRAY));
            invocation.source().sendMessage(line);
        }
    }

    private void wake(Invocation invocation, String server) {
        async.execute(() -> {
            try {
                MarmotClient.WakeAnswer answer = client.wake(server, "console", CONSOLE);
                invocation.source().sendMessage(Component.text(server + ": " + answer.name().toLowerCase(
                        java.util.Locale.ROOT).replace('_', ' '), NamedTextColor.GRAY));
            } catch (IOException e) {
                invocation.source().sendMessage(Component.text("Marmot is not reachable: " + e.getMessage(),
                        NamedTextColor.RED));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
    }

    private static NamedTextColor color(Discovered server) {
        return switch (server.state()) {
            case "running" -> NamedTextColor.GREEN;
            case "starting" -> NamedTextColor.YELLOW;
            case "failed" -> NamedTextColor.RED;
            default -> NamedTextColor.GRAY;
        };
    }
}
