package marmot.testing;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import marmot.api.ApiServer;
import marmot.application.port.backend.CommandSource;
import marmot.application.port.backend.Heartbeat;
import marmot.config.MarmotConfig;
import marmot.domain.command.PendingCommand;
import marmot.domain.status.ReportedStats;
import marmot.domain.status.RunState;
import marmot.local.ConfigSource;
import marmot.local.LocalBackend;
import marmot.local.ServerStore;
import marmot.local.ServerView;
import org.jspecify.annotations.Nullable;

public final class ApiTestServer {
    static final String CONFIG = """
            templates:
              game:
                type: PAPER
                version: 1.21.11
                sleep-after: 5m
            servers:
              lobby:
                port: 25566
            """;

    private ApiTestServer() {}

    public static void main(String[] args) throws Exception {
        String token = argument(args, "--token", "test-token");
        int port = Integer.parseInt(argument(args, "--port", "0"));
        Path dir = Files.createTempDirectory("marmot-test-server");
        Path file = dir.resolve("marmot.yml");
        Files.writeString(file, CONFIG);
        MarmotConfig config = MarmotConfig.load(file, name -> null);
        LocalBackend backend = new LocalBackend(
                ConfigSource.fixed(config),
                new ServerStore(dir.resolve("servers.json")),
                "testtesttesttesttesttesttesttest".getBytes(StandardCharsets.UTF_8),
                Clock.systemUTC());
        ScheduledExecutorService docker = Executors.newSingleThreadScheduledExecutor();
        backend.watchCommands("test", new CommandSource.CommandListener() {
            @Override
            public void onCommand(PendingCommand command) {
                docker.execute(() -> answer(backend, command));
            }

            @Override
            public void onClosed(@Nullable Throwable error) {}
        });
        ScheduledFuture<?> reporting = docker.scheduleAtFixedRate(() -> report(backend), 0, 200, TimeUnit.MILLISECONDS);
        ApiServer api = ApiServer.start(backend, () -> "marmot_up 1\n", token, "127.0.0.1", port);
        System.out.println("listening on " + api.port());
        System.out.flush();
        CountDownLatch done = new CountDownLatch(1);
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            api.close();
            reporting.cancel(false);
            docker.shutdownNow();
            done.countDown();
        }));
        done.await();
    }

    static final Duration BOOT = Duration.ofMillis(600);
    private static final Map<String, Instant> BOOTING = new ConcurrentHashMap<>();
    private static final Set<String> UP = ConcurrentHashMap.newKeySet();

    private static void report(LocalBackend backend) {
        backend.heartbeat(new Heartbeat("test", backend.servers().size(), null, List.of("game")));
        Instant now = Instant.now();
        for (ServerView view : backend.servers()) {
            if (view.definition().stopped()) {
                BOOTING.remove(view.name());
                UP.remove(view.name());
                backend.reportStatus(view.name(), RunState.STOPPED, null, null);
                continue;
            }
            if (view.status().equals(ServerView.STARTING) && UP.remove(view.name())) {
                BOOTING.put(view.name(), now);
            }
            Instant since = BOOTING.computeIfAbsent(view.name(), name -> now);
            if (Duration.between(since, now).compareTo(BOOT) >= 0) {
                backend.reportStatus(view.name(), RunState.RUNNING, null, new ReportedStats(1.5, 512, 2048, 0, 20));
                UP.add(view.name());
            }
        }
    }

    private static void answer(LocalBackend backend, PendingCommand command) {
        boolean running = backend.server(command.serverId())
                .map(view -> view.status().equals(ServerView.RUNNING))
                .orElse(false);
        if (!running) {
            backend.completeCommand(command.id(), false, "the server is not running", null);
            return;
        }
        switch (command.type()) {
            case EXECUTE -> backend.completeCommand(command.id(), true, output(command.commandText()), null);
            case CONSOLE_TAIL -> backend.completeCommand(
                    command.id(), true, String.join("\n", lines(command.args().get("lines"))), null);
            case RESTART -> backend.completeCommand(command.id(), true, "restarted", null);
            default -> backend.completeCommand(command.id(), false, "unsupported command", null);
        }
    }

    private static String output(String command) {
        if (command.equals("list")) {
            return "There are 0 of a max of 20 players online: ";
        }
        return "Unknown or incomplete command: " + command;
    }

    private static List<String> lines(@Nullable String wanted) {
        int count = wanted == null ? 3 : Math.min(3, Integer.parseInt(wanted));
        return List.of("[Server thread/INFO]: Starting minecraft server",
                        "[Server thread/INFO]: Preparing level \"world\"",
                        "[Server thread/INFO]: Done (3.1s)! For help, type \"help\"")
                .subList(3 - count, 3);
    }

    private static String argument(String[] args, String name, String fallback) {
        for (int i = 0; i + 1 < args.length; i++) {
            if (args[i].equals(name)) {
                return args[i + 1];
            }
        }
        return fallback;
    }
}
