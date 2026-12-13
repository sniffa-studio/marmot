package marmot.command;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import marmot.application.command.dispatch.RecentCommands;
import marmot.concurrency.KeyedLanes;
import marmot.domain.command.PendingCommand;
import marmot.domain.container.ContainerStats;
import marmot.domain.server.DesiredServer;
import marmot.fake.FakeAgentBackendClient;
import marmot.fake.FakeContainerRuntime;
import marmot.fake.FakeRconConnector;
import marmot.files.TestDirectories;
import marmot.testdata.DesiredServers;

class CommandPollerTest {
    private static final String NODE_ID = "node-1";

    @TempDir
    Path root;

    @Test
    void tailsConsoleLogsForAKnownServer() {
        FakeContainerRuntime docker = dockerWithProj1Running();
        docker.containerLogs.put("mc-proj1", "line one\nline two");
        FakeAgentBackendClient backend = new FakeAgentBackendClient();
        backend.desiredServers.add(DesiredServers.aServer()
                .id("srv1")
                .clientProjectId("proj1")
                .image("example/proj1:latest")
                .desiredState(DesiredServer.DesiredState.RUNNING)
                .port(25566)
                .containerName("mc-proj1")
                .build());
        backend.pendingCommands.add(new PendingCommand("cmd1", "srv1", PendingCommand.Type.CONSOLE_TAIL, null));
        CommandPoller poller =
                new CommandPoller(backend, docker, new FakeRconConnector(), NODE_ID, TestDirectories.under(root));

        poller.tick();

        FakeAgentBackendClient.CompletedCommand result = backend.completed.get("cmd1");
        assertTrue(result.success());
        assertEquals("line one\nline two", result.result());
    }

    @Test
    void executesAnRconCommandWhenConfigured() {
        FakeContainerRuntime docker = dockerWithProj1Running();
        FakeAgentBackendClient backend = new FakeAgentBackendClient();
        backend.desiredServers.add(DesiredServers.aServer()
                .id("srv1")
                .clientProjectId("proj1")
                .image("example/proj1:latest")
                .desiredState(DesiredServer.DesiredState.RUNNING)
                .port(25566)
                .containerName("mc-proj1")
                .rconPort(25576)
                .rconPassword("rcon-pass")
                .build());
        backend.pendingCommands.add(new PendingCommand("cmd1", "srv1", PendingCommand.Type.EXECUTE, "say hi"));
        FakeRconConnector rcon = new FakeRconConnector();
        rcon.responses.put("say hi", "Said hi to everyone");
        CommandPoller poller = new CommandPoller(backend, docker, rcon, NODE_ID, TestDirectories.under(root));

        poller.tick();

        assertEquals(List.of("127.0.0.1:25576"), rcon.connectedTo);
        FakeAgentBackendClient.CompletedCommand result = backend.completed.get("cmd1");
        assertTrue(result.success());
        assertEquals("Said hi to everyone", result.result());
    }

    @Test
    void executeFailsCleanlyWithoutRconConfigured() {
        FakeContainerRuntime docker = dockerWithProj1Running();
        FakeAgentBackendClient backend = new FakeAgentBackendClient();
        backend.desiredServers.add(DesiredServers.aServer()
                .id("srv1")
                .clientProjectId("proj1")
                .image("example/proj1:latest")
                .desiredState(DesiredServer.DesiredState.RUNNING)
                .port(25566)
                .containerName("mc-proj1")
                .build());
        backend.pendingCommands.add(new PendingCommand("cmd1", "srv1", PendingCommand.Type.EXECUTE, "say hi"));
        FakeRconConnector rcon = new FakeRconConnector();
        CommandPoller poller = new CommandPoller(backend, docker, rcon, NODE_ID, TestDirectories.under(root));

        poller.tick();

        assertTrue(rcon.connectedTo.isEmpty());
        FakeAgentBackendClient.CompletedCommand result = backend.completed.get("cmd1");
        assertFalse(result.success());
    }

    @Test
    void reportsDockerAndPlayerStatsTogether() {
        FakeContainerRuntime docker = dockerWithProj1Running();
        docker.stats.put("mc-proj1", new ContainerStats(12.5, 512, 1024));
        FakeAgentBackendClient backend = new FakeAgentBackendClient();
        backend.desiredServers.add(DesiredServers.aServer()
                .id("srv1")
                .clientProjectId("proj1")
                .image("example/proj1:latest")
                .desiredState(DesiredServer.DesiredState.RUNNING)
                .port(25566)
                .containerName("mc-proj1")
                .rconPort(25576)
                .rconPassword("rcon-pass")
                .build());
        backend.pendingCommands.add(new PendingCommand("cmd1", "srv1", PendingCommand.Type.STATS, null));
        FakeRconConnector rcon = new FakeRconConnector();
        rcon.responses.put("list", "There are 2 of a max of 20 players online: Alice, Bob");
        CommandPoller poller = new CommandPoller(backend, docker, rcon, NODE_ID, TestDirectories.under(root));

        poller.tick();

        FakeAgentBackendClient.CompletedCommand result = backend.completed.get("cmd1");
        assertTrue(result.success());
        assertEquals(12.5, result.stats().cpuPercent());
        assertEquals(512, result.stats().memoryUsedMb());
        assertEquals(1024, result.stats().memoryLimitMb());
        assertEquals(2, result.stats().playersOnline());
        assertEquals(20, result.stats().playersMax());
    }

    @Test
    void statsWithoutRconReportsZeroPlayers() {
        FakeContainerRuntime docker = dockerWithProj1Running();
        docker.stats.put("mc-proj1", new ContainerStats(1, 1, 1));
        FakeAgentBackendClient backend = new FakeAgentBackendClient();
        backend.desiredServers.add(DesiredServers.aServer()
                .id("srv1")
                .clientProjectId("proj1")
                .image("example/proj1:latest")
                .desiredState(DesiredServer.DesiredState.RUNNING)
                .port(25566)
                .containerName("mc-proj1")
                .build());
        backend.pendingCommands.add(new PendingCommand("cmd1", "srv1", PendingCommand.Type.STATS, null));
        CommandPoller poller =
                new CommandPoller(backend, docker, new FakeRconConnector(), NODE_ID, TestDirectories.under(root));

        poller.tick();

        FakeAgentBackendClient.CompletedCommand result = backend.completed.get("cmd1");
        assertEquals(0, result.stats().playersOnline());
        assertEquals(0, result.stats().playersMax());
    }

    @Test
    void unknownServerFailsWithoutTouchingDockerOrRcon() {
        FakeContainerRuntime docker = dockerWithProj1Running();
        FakeAgentBackendClient backend = new FakeAgentBackendClient();
        backend.pendingCommands.add(
                new PendingCommand("cmd1", "does-not-exist", PendingCommand.Type.CONSOLE_TAIL, null));
        CommandPoller poller =
                new CommandPoller(backend, docker, new FakeRconConnector(), NODE_ID, TestDirectories.under(root));

        poller.tick();

        assertFalse(backend.completed.get("cmd1").success());
    }

    @Test
    void aFailedDiscoverServersFailsEveryPendingCommand() {
        FakeAgentBackendClient backend = new FakeAgentBackendClient();
        backend.failDiscover = true;
        backend.pendingCommands.add(new PendingCommand("cmd1", "srv1", PendingCommand.Type.CONSOLE_TAIL, null));
        backend.pendingCommands.add(new PendingCommand("cmd2", "srv2", PendingCommand.Type.STATS, null));
        CommandPoller poller = new CommandPoller(
                backend, new FakeContainerRuntime(), new FakeRconConnector(), NODE_ID, TestDirectories.under(root));

        poller.tick();

        assertFalse(backend.completed.get("cmd1").success());
        assertFalse(backend.completed.get("cmd2").success());
    }

    @Test
    void doesNothingWhenNothingIsPending() {
        FakeAgentBackendClient backend = new FakeAgentBackendClient();
        backend.failDiscover = true;
        CommandPoller poller = new CommandPoller(
                backend, new FakeContainerRuntime(), new FakeRconConnector(), NODE_ID, TestDirectories.under(root));

        poller.tick();

        assertTrue(backend.completed.isEmpty());
    }

    @Test
    void aCommandPushedAndThenSweptRunsOnce() {
        FakeAgentBackendClient backend = new FakeAgentBackendClient();
        backend.desiredServers.add(DesiredServers.aServer()
                .id("srv1")
                .clientProjectId("proj1")
                .image("example/proj1:latest")
                .desiredState(DesiredServer.DesiredState.RUNNING)
                .port(25566)
                .containerName("mc-proj1")
                .rconPort(25576)
                .rconPassword("rcon-pass")
                .build());
        PendingCommand command = new PendingCommand("cmd1", "srv1", PendingCommand.Type.EXECUTE, "say hi");
        backend.pendingCommands.add(command);
        FakeRconConnector rcon = new FakeRconConnector();
        rcon.responses.put("say hi", "Said hi to everyone");
        CommandPoller poller =
                new CommandPoller(backend, new FakeContainerRuntime(), rcon, NODE_ID, TestDirectories.under(root));

        poller.executePushed(command);
        poller.tick();
        poller.executePushed(command);

        assertEquals(List.of("127.0.0.1:25576"), rcon.connectedTo);
        assertTrue(backend.completed.get("cmd1").success());
    }

    @Test
    void recentCommandsForgetTheOldestBeyondCapacity() {
        RecentCommands recent = new RecentCommands(2);

        for (String id : List.of("a", "b", "c")) {
            assertTrue(recent.begin(id));
            recent.reported(id);
            recent.end(id);
        }

        assertTrue(recent.begin("a"));
        assertFalse(recent.begin("c"));
    }

    @Test
    void restartRemovesTheContainerSoTheReconcilerRebuildsIt() {
        FakeContainerRuntime docker = dockerWithProj1Running();
        FakeAgentBackendClient backend = new FakeAgentBackendClient();
        backend.desiredServers.add(DesiredServers.aServer()
                .id("srv1")
                .clientProjectId("proj1")
                .image("example/proj1:latest")
                .desiredState(DesiredServer.DesiredState.RUNNING)
                .port(25566)
                .containerName("mc-proj1")
                .build());
        backend.pendingCommands.add(new PendingCommand("cmd1", "srv1", PendingCommand.Type.RESTART, null));
        CommandPoller poller =
                new CommandPoller(backend, docker, new FakeRconConnector(), NODE_ID, TestDirectories.under(root));

        poller.tick();

        assertEquals(List.of("mc-proj1"), docker.removed);
        assertTrue(backend.completed.get("cmd1").success());
    }

    @Test
    void restartLeavesAStoppedServerAlone() {
        FakeContainerRuntime docker = dockerWithProj1Running();
        FakeAgentBackendClient backend = new FakeAgentBackendClient();
        backend.desiredServers.add(DesiredServers.aServer()
                .id("srv1")
                .clientProjectId("proj1")
                .image("example/proj1:latest")
                .desiredState(DesiredServer.DesiredState.STOPPED)
                .port(25566)
                .containerName("mc-proj1")
                .build());
        backend.pendingCommands.add(new PendingCommand("cmd1", "srv1", PendingCommand.Type.RESTART, null));
        CommandPoller poller =
                new CommandPoller(backend, docker, new FakeRconConnector(), NODE_ID, TestDirectories.under(root));

        poller.tick();

        assertTrue(docker.removed.isEmpty());
        assertFalse(backend.completed.get("cmd1").success());
    }

    @Test
    void restartWithoutAContainerWaitsForTheReconciler() {
        FakeContainerRuntime docker = new FakeContainerRuntime();
        FakeAgentBackendClient backend = new FakeAgentBackendClient();
        backend.desiredServers.add(DesiredServers.aServer()
                .id("srv1")
                .clientProjectId("proj1")
                .image("example/proj1:latest")
                .desiredState(DesiredServer.DesiredState.RUNNING)
                .port(25566)
                .containerName("mc-proj1")
                .build());
        backend.pendingCommands.add(new PendingCommand("cmd1", "srv1", PendingCommand.Type.RESTART, null));
        CommandPoller poller =
                new CommandPoller(backend, docker, new FakeRconConnector(), NODE_ID, TestDirectories.under(root));

        poller.tick();

        assertTrue(docker.removed.isEmpty());
        assertTrue(backend.completed.get("cmd1").success());
    }

    @Test
    void aKnownServerNeedsNoTripToTheBackend() {
        FakeContainerRuntime docker = dockerWithProj1Running();
        FakeAgentBackendClient backend = new FakeAgentBackendClient();
        marmot.backend.KnownServers known =
                new marmot.backend.KnownServers(backend, NODE_ID);
        known.update(List.of(DesiredServers.aServer()
                .id("srv1")
                .clientProjectId("proj1")
                .image("example/proj1:latest")
                .desiredState(DesiredServer.DesiredState.RUNNING)
                .port(25566)
                .containerName("mc-proj1")
                .build()));
        CommandPoller poller = new CommandPoller(
                backend, docker, new FakeRconConnector(), NODE_ID, known, KeyedLanes.inline());

        poller.executePushed(new PendingCommand("cmd1", "srv1", PendingCommand.Type.CONSOLE_TAIL, null));

        assertTrue(backend.completed.get("cmd1").success());
        assertEquals(0, backend.discoverCalls);
    }

    @Test
    void aRestartChecksTheLatestStateFirst() {
        FakeContainerRuntime docker = dockerWithProj1Running();
        FakeAgentBackendClient backend = new FakeAgentBackendClient();
        backend.desiredServers.add(DesiredServers.aServer()
                .id("srv1")
                .clientProjectId("proj1")
                .image("example/proj1:latest")
                .desiredState(DesiredServer.DesiredState.RUNNING)
                .port(25566)
                .containerName("mc-proj1")
                .build());
        marmot.backend.KnownServers known =
                new marmot.backend.KnownServers(backend, NODE_ID);
        known.update(List.of(DesiredServers.aServer()
                .id("srv1")
                .clientProjectId("proj1")
                .image("example/proj1:latest")
                .desiredState(DesiredServer.DesiredState.STOPPED)
                .port(25566)
                .containerName("mc-proj1")
                .build()));
        CommandPoller poller = new CommandPoller(
                backend, docker, new FakeRconConnector(), NODE_ID, known, KeyedLanes.inline());

        poller.executePushed(new PendingCommand("cmd1", "srv1", PendingCommand.Type.RESTART, null));

        assertTrue(backend.completed.get("cmd1").success());
        assertEquals(List.of("mc-proj1"), docker.removed);
    }

    @Test
    void aFailedCompletionIsRetriedAndNotRunAgain() {
        FakeContainerRuntime docker = dockerWithProj1Running();
        FakeAgentBackendClient backend = new FakeAgentBackendClient();
        backend.desiredServers.add(DesiredServers.aServer()
                .id("srv1")
                .clientProjectId("proj1")
                .image("example/proj1:latest")
                .desiredState(DesiredServer.DesiredState.RUNNING)
                .port(25566)
                .containerName("mc-proj1")
                .build());
        PendingCommand command = new PendingCommand("cmd1", "srv1", PendingCommand.Type.RESTART, null);
        backend.completeFailures = 1;
        CommandPoller poller = new CommandPoller(
                backend,
                docker,
                new FakeRconConnector(),
                NODE_ID,
                TestDirectories.under(root),
                KeyedLanes.inline(),
                Duration.ZERO);

        poller.executePushed(command);

        assertTrue(backend.completed.get("cmd1").success());
        assertEquals(List.of("mc-proj1"), docker.removed);
    }

    @Test
    void aCommandWhoseCompletionKeepsFailingIsReportedOnTheNextSightingWithoutRerunning() {
        FakeContainerRuntime docker = dockerWithProj1Running();
        FakeAgentBackendClient backend = new FakeAgentBackendClient();
        backend.desiredServers.add(DesiredServers.aServer()
                .id("srv1")
                .clientProjectId("proj1")
                .image("example/proj1:latest")
                .desiredState(DesiredServer.DesiredState.RUNNING)
                .port(25566)
                .containerName("mc-proj1")
                .build());
        PendingCommand command = new PendingCommand("cmd1", "srv1", PendingCommand.Type.RESTART, null);
        backend.completeFailures = 3;
        CommandPoller poller = new CommandPoller(
                backend,
                docker,
                new FakeRconConnector(),
                NODE_ID,
                TestDirectories.under(root),
                KeyedLanes.inline(),
                Duration.ZERO);

        poller.executePushed(command);
        assertTrue(backend.completed.isEmpty());

        poller.executePushed(command);
        poller.executePushed(command);

        assertTrue(backend.completed.get("cmd1").success());
        assertEquals(List.of("mc-proj1"), docker.removed);
    }

    @Test
    void aBusyServerLeavesTheCommandPendingForTheNextSweep() throws Exception {
        FakeContainerRuntime docker = dockerWithProj1Running();
        FakeAgentBackendClient backend = new FakeAgentBackendClient();
        backend.desiredServers.add(DesiredServers.aServer()
                .id("srv1")
                .clientProjectId("proj1")
                .image("example/proj1:latest")
                .desiredState(DesiredServer.DesiredState.RUNNING)
                .port(25566)
                .containerName("mc-proj1")
                .build());
        PendingCommand command = new PendingCommand("cmd1", "srv1", PendingCommand.Type.RESTART, null);
        KeyedLanes workers = KeyedLanes.parallel();
        CommandPoller poller = new CommandPoller(
                backend, docker, new FakeRconConnector(), NODE_ID, TestDirectories.under(root), workers, Duration.ZERO);
        CountDownLatch release = new CountDownLatch(1);
        workers.submit("mc-proj1", () -> {
            try {
                release.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });

        poller.executePushed(command);

        assertTrue(docker.removed.isEmpty());
        assertTrue(backend.completed.isEmpty());

        release.countDown();
        Awaitility.await().atMost(Duration.ofSeconds(5)).until(() -> workers.busyCount() == 0);
        poller.executePushed(command);
        Awaitility.await().atMost(Duration.ofSeconds(5)).until(() -> !backend.completed.isEmpty());

        assertEquals(List.of("mc-proj1"), docker.removed);
        assertTrue(backend.completed.get("cmd1").success());
    }

    @Test
    void restartRunsOnTheServersWorkerThread() {
        FakeContainerRuntime docker = dockerWithProj1Running();
        FakeAgentBackendClient backend = new FakeAgentBackendClient();
        backend.desiredServers.add(DesiredServers.aServer()
                .id("srv1")
                .clientProjectId("proj1")
                .image("example/proj1:latest")
                .desiredState(DesiredServer.DesiredState.RUNNING)
                .port(25566)
                .containerName("mc-proj1")
                .build());
        KeyedLanes workers = KeyedLanes.parallel();
        CommandPoller poller = new CommandPoller(
                backend, docker, new FakeRconConnector(), NODE_ID, TestDirectories.under(root), workers, Duration.ZERO);

        poller.executePushed(new PendingCommand("cmd1", "srv1", PendingCommand.Type.RESTART, null));

        Awaitility.await().atMost(Duration.ofSeconds(5)).until(() -> !backend.completed.isEmpty());
        assertTrue(backend.completed.get("cmd1").success());
        assertEquals("marmot-server-", docker.removedOn.get(0).substring(0, "marmot-server-".length()));
    }


    private static FakeContainerRuntime dockerWithProj1Running() {
        FakeContainerRuntime docker = new FakeContainerRuntime();
        docker.running.add("mc-proj1");
        return docker;
    }
}
