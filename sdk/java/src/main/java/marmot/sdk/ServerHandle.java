package marmot.sdk;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import marmot.sdk.model.Command;
import marmot.sdk.model.CommandResult;
import marmot.sdk.model.Server;
import marmot.sdk.model.ServerStatus;
import marmot.sdk.model.State;
import marmot.sdk.model.UpdateServer;
import marmot.sdk.model.Wake;
import marmot.sdk.model.Woken;

public final class ServerHandle {
    private static final Duration POLL = Duration.ofSeconds(1);

    private final MarmotApi api;
    private final String name;

    ServerHandle(MarmotApi api, String name) {
        this.api = api;
        this.name = name;
    }

    public String name() {
        return name;
    }

    public Server get() {
        return api.getServer(name);
    }

    public Server update(UpdateServer change) {
        return api.updateServer(name, change);
    }

    public Server start() {
        return update(UpdateServer.builder().state(State.RUNNING).build());
    }

    public Server stop() {
        return update(UpdateServer.builder().state(State.STOPPED).build());
    }

    public Server sleep() {
        return update(UpdateServer.builder().state(State.ASLEEP).build());
    }

    public Server sleepAfter(String duration) {
        return update(UpdateServer.builder().sleepAfter(duration).build());
    }

    public Woken wake() {
        return api.wake(Wake.builder().server(name).build());
    }

    public CommandResult restart() {
        return api.restartServer(name);
    }

    public CommandResult command(String command) {
        return api.runCommand(name, Command.builder().command(command).build());
    }

    public List<String> console(int lines) {
        return api.getConsole(name, lines).lines();
    }

    public void delete() {
        api.deleteServer(name);
    }

    public Server awaitRunning(Duration timeout) {
        Instant deadline = Instant.now().plus(timeout);
        while (true) {
            Server server = get();
            if (server.status() == ServerStatus.RUNNING) {
                return server;
            }
            if (server.status() == ServerStatus.FAILED) {
                throw new MarmotException(0, name + " failed to start: " + server.message());
            }
            if (Instant.now().isAfter(deadline)) {
                throw new MarmotException(0, name + " did not start within " + timeout.toSeconds() + "s");
            }
            try {
                Thread.sleep(POLL.toMillis());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new MarmotException(0, "interrupted while waiting for " + name, e);
            }
        }
    }
}
