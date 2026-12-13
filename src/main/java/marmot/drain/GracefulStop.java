package marmot.drain;

import java.io.EOFException;
import java.io.IOException;
import java.net.SocketException;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import marmot.adapter.rcon.PlayerCount;
import marmot.application.port.runtime.ContainerRuntime;
import marmot.application.port.runtime.RconClient;
import marmot.application.port.runtime.RconConnector;
import marmot.domain.server.DesiredServer;
import marmot.domain.server.Reach;

public final class GracefulStop {
    private static final Logger LOGGER = LoggerFactory.getLogger(GracefulStop.class);

    static final Duration RETRY_AFTER = Duration.ofSeconds(2);

    public enum Reason {
        STOP("This server is stopping", "This server has stopped."),
        RESTART("This server is restarting", "This server is restarting, join again in a moment."),
        UPDATE("This server is being updated", "This server is being updated, join again in a moment.");

        private final String warning;
        private final String kick;

        Reason(String warning, String kick) {
            this.warning = warning;
            this.kick = kick;
        }

        String warning(Duration wait) {
            return warning + " in " + wait.toSeconds() + " seconds.";
        }

        String kick() {
            return kick;
        }
    }

    @FunctionalInterface
    public interface Sleeper {
        void sleep(Duration duration) throws InterruptedException;
    }

    private final ContainerRuntime docker;
    private final RconConnector rcon;
    private final Duration warning;
    private final Sleeper sleeper;

    public GracefulStop(ContainerRuntime docker, RconConnector rcon, Duration warning) {
        this(docker, rcon, warning, duration -> Thread.sleep(duration.toMillis()));
    }

    public GracefulStop(ContainerRuntime docker, RconConnector rcon, Duration warning, Sleeper sleeper) {
        this.docker = docker;
        this.rcon = rcon;
        this.warning = warning;
        this.sleeper = sleeper;
    }

    public void stop(DesiredServer server, Reason reason) throws IOException, InterruptedException {
        drain(server, reason);
        docker.stopAndRemove(server.containerName());
    }

    public void drain(DesiredServer server, Reason reason) {
        if (rcon == null || !server.hasRcon()) {
            return;
        }
        AtomicBoolean warned = new AtomicBoolean();
        try {
            try {
                drainOnce(server, reason, warned);
            } catch (IOException e) {
                if (!connectionLost(e)) {
                    throw e;
                }
                LOGGER.info("rcon of server {} dropped the drain ({}), trying once more", server.id(), e.toString());
                sleeper.sleep(RETRY_AFTER);
                drainOnce(server, reason, warned);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            LOGGER.warn(
                    "graceful drain failed for server {}, stopping it without moving players first", server.id(), e);
        }
    }

    private void drainOnce(DesiredServer server, Reason reason, AtomicBoolean warned)
            throws IOException, InterruptedException {
        try (RconClient client = rcon.connect(Reach.host(server), Reach.rconPort(server), server.rconPassword())) {
            if (PlayerCount.parse(client.sendCommand("list")).online() > 0) {
                if (!warned.get()) {
                    client.sendCommand(tellraw(reason.warning(warning)));
                    warned.set(true);
                    sleeper.sleep(warning);
                }
                client.sendCommand("kick @a " + reason.kick());
            }
            client.sendCommand("save-all flush");
        }
    }

    static boolean connectionLost(Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof SocketException || cause instanceof EOFException) {
                return true;
            }
        }
        return false;
    }

    static String tellraw(String text) {
        return "tellraw @a {\"text\":\"" + text.replace("\\", "\\\\").replace("\"", "\\\"")
                + "\",\"color\":\"yellow\"}";
    }
}
