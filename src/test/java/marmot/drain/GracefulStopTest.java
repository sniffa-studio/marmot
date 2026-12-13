package marmot.drain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.lang.reflect.Proxy;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import marmot.application.port.runtime.ContainerRuntime;
import marmot.application.port.runtime.RconClient;
import marmot.application.port.runtime.RconConnector;
import marmot.domain.server.DesiredServer;
import marmot.testdata.DesiredServers;

class GracefulStopTest {
    private static final DesiredServer WITH_RCON = DesiredServers.aServer()
            .id("srv1")
            .clientProjectId("proj1")
            .image("example/proj1:latest")
            .desiredState(DesiredServer.DesiredState.RUNNING)
            .port(25566)
            .containerName("mc-proj1")
            .rconPort(25576)
            .rconPassword("rcon-pass")
            .build();
    private static final DesiredServer WITHOUT_RCON = DesiredServers.aServer()
            .id("srv1")
            .clientProjectId("proj1")
            .image("example/proj1:latest")
            .desiredState(DesiredServer.DesiredState.RUNNING)
            .port(25566)
            .containerName("mc-proj1")
            .build();

    private final List<String> removed = new ArrayList<>();
    private final List<String> commands = new ArrayList<>();
    private final List<Duration> slept = new ArrayList<>();
    private final ContainerRuntime docker = (ContainerRuntime) Proxy.newProxyInstance(
            ContainerRuntime.class.getClassLoader(), new Class<?>[] {ContainerRuntime.class}, (proxy, method, args) -> {
                if (method.getName().equals("stopAndRemove")) {
                    removed.add((String) args[0]);
                }
                return null;
            });

    private RconConnector rcon(String listAnswer, boolean failConnect) {
        return (host, port, password) -> {
            if (failConnect) {
                throw new IOException("simulated");
            }
            return new RconClient() {
                @Override
                public String sendCommand(String command) {
                    commands.add(command);
                    return command.equals("list") ? listAnswer : "";
                }

                @Override
                public void close() {}
            };
        };
    }

    @Test
    void warnsKicksSavesThenStopsWhenPlayersAreOnline() throws Exception {
        GracefulStop stop = new GracefulStop(
                docker,
                rcon("There are 2 of a max of 20 players online: Alex, Sam", false),
                Duration.ofSeconds(10),
                slept::add);

        stop.stop(WITH_RCON, GracefulStop.Reason.RESTART);

        assertEquals(4, commands.size());
        assertEquals("list", commands.get(0));
        assertTrue(commands.get(1).startsWith("tellraw @a "));
        assertTrue(commands.get(1).contains("restarting"));
        assertTrue(commands.get(2).startsWith("kick @a "));
        assertEquals("save-all flush", commands.get(3));
        assertEquals(List.of(Duration.ofSeconds(10)), slept);
        assertEquals(List.of("mc-proj1"), removed);
    }

    @Test
    void skipsTheWarningOnAnEmptyServer() throws Exception {
        GracefulStop stop = new GracefulStop(
                docker, rcon("There are 0 of a max of 20 players online:", false), Duration.ofSeconds(10), slept::add);

        stop.stop(WITH_RCON, GracefulStop.Reason.STOP);

        assertEquals(List.of("list", "save-all flush"), commands);
        assertTrue(slept.isEmpty());
        assertEquals(List.of("mc-proj1"), removed);
    }

    @Test
    void stopsEvenWhenRconIsDown() throws Exception {
        GracefulStop stop = new GracefulStop(docker, rcon("", true), Duration.ofSeconds(10), slept::add);

        stop.stop(WITH_RCON, GracefulStop.Reason.UPDATE);

        assertTrue(commands.isEmpty());
        assertEquals(List.of("mc-proj1"), removed);
    }

    @Test
    void aRefusedConnectionIsTriedOnceMoreBeforeGivingUp() throws Exception {
        int[] attempts = {0};
        RconConnector refusedOnce = (host, port, password) -> {
            if (attempts[0]++ == 0) {
                throw new java.net.ConnectException("Connection refused");
            }
            return rcon("There are 1 of a max of 20 players online: Alex", false)
                    .connect(host, port, password);
        };
        GracefulStop stop = new GracefulStop(docker, refusedOnce, Duration.ofSeconds(10), slept::add);

        stop.stop(WITH_RCON, GracefulStop.Reason.STOP);

        assertEquals(2, attempts[0]);
        assertEquals(4, commands.size());
        assertTrue(commands.get(2).startsWith("kick @a "));
        assertEquals(List.of(GracefulStop.RETRY_AFTER, Duration.ofSeconds(10)), slept);
        assertEquals(List.of("mc-proj1"), removed);
    }

    @Test
    void aConnectionResetAfterTheWarningKicksWithoutWarningAgain() throws Exception {
        int[] attempts = {0};
        RconConnector resetOnce = (host, port, password) -> {
            int attempt = attempts[0]++;
            return new RconClient() {
                @Override
                public String sendCommand(String command) throws IOException {
                    if (attempt == 0 && command.startsWith("kick")) {
                        throw new java.net.SocketException("Connection reset");
                    }
                    commands.add(command);
                    return command.equals("list") ? "There are 1 of a max of 20 players online: Alex" : "";
                }

                @Override
                public void close() {}
            };
        };
        GracefulStop stop = new GracefulStop(docker, resetOnce, Duration.ofSeconds(10), slept::add);

        stop.stop(WITH_RCON, GracefulStop.Reason.STOP);

        assertEquals(
                1,
                commands.stream()
                        .filter(command -> command.startsWith("tellraw"))
                        .count());
        assertEquals(
                1,
                commands.stream().filter(command -> command.startsWith("kick")).count());
        assertEquals("save-all flush", commands.get(commands.size() - 1));
        assertEquals(List.of(Duration.ofSeconds(10), GracefulStop.RETRY_AFTER), slept);
    }

    @Test
    void aWrongPasswordIsNotRetried() throws Exception {
        int[] attempts = {0};
        RconConnector wrongPassword = (host, port, password) -> {
            attempts[0]++;
            throw new IOException("RCON authentication failed (wrong password)");
        };
        GracefulStop stop = new GracefulStop(docker, wrongPassword, Duration.ofSeconds(10), slept::add);

        stop.stop(WITH_RCON, GracefulStop.Reason.STOP);

        assertEquals(1, attempts[0]);
        assertEquals(List.of("mc-proj1"), removed);
    }

    @Test
    void serversWithoutRconAreStoppedDirectly() throws Exception {
        GracefulStop stop = new GracefulStop(docker, rcon("", false), Duration.ofSeconds(10), slept::add);

        stop.stop(WITHOUT_RCON, GracefulStop.Reason.STOP);

        assertTrue(commands.isEmpty());
        assertEquals(List.of("mc-proj1"), removed);
    }

    @Test
    void tellrawEscapesQuotes() {
        assertEquals("tellraw @a {\"text\":\"a \\\"b\\\"\",\"color\":\"yellow\"}", GracefulStop.tellraw("a \"b\""));
    }
}
