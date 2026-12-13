package marmot.reconcile.assembly;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import marmot.adapter.rcon.DefaultRconConnector;
import marmot.adapter.status.JsonStatusRepository;
import marmot.application.port.in.ReconcileResult;
import marmot.application.port.runtime.RconConnector;
import marmot.application.reconcile.observe.HangProbe;
import marmot.domain.container.ContainerStats;
import marmot.domain.server.DesiredServer;
import marmot.domain.status.RunState;
import marmot.fake.FakeAgentBackendClient;
import marmot.fake.FakeContainerRuntime;
import marmot.fake.FakeRconConnector;
import marmot.files.TestDirectories;
import marmot.health.RestartWindow;
import marmot.testdata.DesiredServers;

class ReconcilerTest {
    private static final String NODE_ID = "node-1";

    @TempDir
    Path root;

    private Reconciler ready(
            FakeAgentBackendClient backend, FakeContainerRuntime docker, JsonStatusRepository statusStore) {
        return ready(
                backend, docker, statusStore, new DefaultRconConnector(Duration.ofSeconds(5)), Duration.ofSeconds(10));
    }

    private Reconciler ready(
            FakeAgentBackendClient backend,
            FakeContainerRuntime docker,
            JsonStatusRepository statusStore,
            RconConnector rcon,
            Duration drainWait) {
        return ready(backend, docker, statusStore, rcon, drainWait, HangProbe.OFF);
    }

    private Reconciler ready(
            FakeAgentBackendClient backend,
            FakeContainerRuntime docker,
            JsonStatusRepository statusStore,
            RconConnector rcon,
            Duration drainWait,
            HangProbe hangWatch) {
        return Reconciler.builder(backend, docker, statusStore, NODE_ID, TestDirectories.under(root))
                .rcon(rcon)
                .drainWait(drainWait)
                .readiness(port -> true)
                .hangWatch(hangWatch)
                .build();
    }

    @Test
    void startsAContainerThatShouldBeRunningButIsnt() throws Exception {
        FakeContainerRuntime docker = new FakeContainerRuntime();
        FakeAgentBackendClient backend = new FakeAgentBackendClient();
        Reconciler reconciler = ready(backend, docker, new JsonStatusRepository());

        DesiredServer server = DesiredServers.aServer()
                .id("srv1")
                .clientProjectId("proj1")
                .image("example/proj1:latest")
                .desiredState(DesiredServer.DesiredState.RUNNING)
                .port(25566)
                .containerName("mc-proj1")
                .build();

        ReconcileResult result = reconciler.reconcileOne(server);

        assertEquals(ReconcileResult.STARTED, result);
        assertTrue(docker.isRunning("mc-proj1"));

        assertNull(backend.reportedStates.get("srv1"));
    }

    @Test
    void doesNothingWhenAlreadyRunning() throws Exception {
        FakeContainerRuntime docker = new FakeContainerRuntime();
        docker.running.add("mc-proj1");
        docker.existing.add("mc-proj1");
        FakeAgentBackendClient backend = new FakeAgentBackendClient();
        Reconciler reconciler = ready(backend, docker, new JsonStatusRepository());

        DesiredServer server = DesiredServers.aServer()
                .id("srv1")
                .clientProjectId("proj1")
                .image("example/proj1:latest")
                .desiredState(DesiredServer.DesiredState.RUNNING)
                .port(25566)
                .containerName("mc-proj1")
                .build();

        ReconcileResult result = reconciler.reconcileOne(server);

        assertEquals(ReconcileResult.ALREADY_SATISFIED, result);
        assertEquals(RunState.RUNNING, backend.reportedStates.get("srv1"));
    }

    @Test
    void doesNotReportRunningUntilTheServerAcceptsConnections() throws Exception {
        FakeContainerRuntime docker = new FakeContainerRuntime();
        docker.running.add("mc-proj1");
        docker.existing.add("mc-proj1");
        FakeAgentBackendClient backend = new FakeAgentBackendClient();
        Reconciler reconciler = Reconciler.builder(
                        backend, docker, new JsonStatusRepository(), NODE_ID, TestDirectories.under(root))
                .readiness(port -> false)
                .build();

        DesiredServer server = DesiredServers.aServer()
                .id("srv1")
                .clientProjectId("proj1")
                .image("example/proj1:latest")
                .desiredState(DesiredServer.DesiredState.RUNNING)
                .port(25566)
                .containerName("mc-proj1")
                .build();

        ReconcileResult result = reconciler.reconcileOne(server);

        assertEquals(ReconcileResult.STARTING, result);
        assertFalse(backend.reportedStates.containsKey("srv1"));
        assertTrue(docker.isRunning("mc-proj1"), "it is still starting, not to be torn down");
    }

    @Test
    void leavesAnUnlabelledContainerAlone() throws Exception {
        FakeContainerRuntime docker = new FakeContainerRuntime();
        docker.running.add("mc-proj1");
        docker.existing.add("mc-proj1");
        FakeAgentBackendClient backend = new FakeAgentBackendClient();
        Reconciler reconciler = ready(backend, docker, new JsonStatusRepository());

        DesiredServer server = DesiredServers.aServer()
                .id("srv1")
                .clientProjectId("proj1")
                .image("example/proj1:latest")
                .desiredState(DesiredServer.DesiredState.RUNNING)
                .port(25566)
                .containerName("mc-proj1")
                .build();

        ReconcileResult result = reconciler.reconcileOne(server);

        assertEquals(ReconcileResult.ALREADY_SATISFIED, result);
        assertTrue(docker.isRunning("mc-proj1"));
    }

    @Test
    void recreatesAContainerBuiltFromAnOlderConfiguration() throws Exception {
        FakeContainerRuntime docker = new FakeContainerRuntime();
        docker.running.add("mc-proj1");
        docker.existing.add("mc-proj1");
        docker.specLabels.put("mc-proj1", "somethingelse");
        FakeAgentBackendClient backend = new FakeAgentBackendClient();
        Reconciler reconciler = ready(backend, docker, new JsonStatusRepository());

        DesiredServer server = DesiredServers.aServer()
                .id("srv1")
                .clientProjectId("proj1")
                .image("example/proj1:latest")
                .desiredState(DesiredServer.DesiredState.RUNNING)
                .port(25566)
                .containerName("mc-proj1")
                .build();

        ReconcileResult result = reconciler.reconcileOne(server);

        assertEquals(ReconcileResult.RECONFIGURED, result);
        assertFalse(docker.isRunning("mc-proj1"));
    }

    @Test
    void keepsTheRunningContainerWhenTheReplacementImageCannotBeObtained() throws Exception {
        FakeContainerRuntime docker = new FakeContainerRuntime();
        docker.running.add("mc-proj1");
        docker.existing.add("mc-proj1");
        docker.specLabels.put("mc-proj1", "somethingelse");
        docker.unobtainableImages.add("example/proj1:typo");
        FakeAgentBackendClient backend = new FakeAgentBackendClient();
        Reconciler reconciler = ready(backend, docker, new JsonStatusRepository());

        DesiredServer server = DesiredServers.aServer()
                .id("srv1")
                .clientProjectId("proj1")
                .image("example/proj1:typo")
                .desiredState(DesiredServer.DesiredState.RUNNING)
                .port(25566)
                .containerName("mc-proj1")
                .build();

        ReconcileResult result = reconciler.reconcileOne(server);

        assertEquals(ReconcileResult.FAILED, result);
        assertTrue(docker.isRunning("mc-proj1"), "the running container must survive");
        assertTrue(docker.exists("mc-proj1"), "and must not have been removed");
    }

    @Test
    void stopsAContainerThatShouldNotBeRunning() throws Exception {
        FakeContainerRuntime docker = new FakeContainerRuntime();
        docker.running.add("mc-proj1");
        docker.existing.add("mc-proj1");
        FakeAgentBackendClient backend = new FakeAgentBackendClient();
        Reconciler reconciler = ready(backend, docker, new JsonStatusRepository());

        DesiredServer server = DesiredServers.aServer()
                .id("srv1")
                .clientProjectId("proj1")
                .image("example/proj1:latest")
                .desiredState(DesiredServer.DesiredState.STOPPED)
                .port(25566)
                .containerName("mc-proj1")
                .build();

        ReconcileResult result = reconciler.reconcileOne(server);

        assertEquals(ReconcileResult.STOPPED, result);
        assertTrue(docker.running.isEmpty());
        assertEquals(RunState.STOPPED, backend.reportedStates.get("srv1"));
    }

    @Test
    void stopsAContainerEvenWhenInspectClaimsItIsAlreadyGone() throws Exception {
        FakeContainerRuntime docker = new FakeContainerRuntime();
        docker.running.add("mc-proj1");
        docker.existing.add("mc-proj1");

        docker.invisibleToInspect.add("mc-proj1");
        FakeAgentBackendClient backend = new FakeAgentBackendClient();
        Reconciler reconciler = ready(backend, docker, new JsonStatusRepository());

        DesiredServer server = DesiredServers.aServer()
                .id("srv1")
                .clientProjectId("proj1")
                .image("example/proj1:latest")
                .desiredState(DesiredServer.DesiredState.STOPPED)
                .port(25566)
                .containerName("mc-proj1")
                .build();

        ReconcileResult result = reconciler.reconcileOne(server);

        assertEquals(ReconcileResult.STOPPED, result);
        assertTrue(docker.running.isEmpty(), "reporting STOPPED without stopping is the bug this guards");
        assertEquals(RunState.STOPPED, backend.reportedStates.get("srv1"));
    }

    @Test
    void doesNotRecreateALiveContainerWhenInspectClaimsItIsGone() throws Exception {
        FakeContainerRuntime docker = new FakeContainerRuntime();
        docker.running.add("mc-proj1");
        docker.existing.add("mc-proj1");

        docker.invisibleToInspect.add("mc-proj1");
        FakeAgentBackendClient backend = new FakeAgentBackendClient();
        Reconciler reconciler = ready(backend, docker, new JsonStatusRepository());

        DesiredServer server = DesiredServers.aServer()
                .id("srv1")
                .clientProjectId("proj1")
                .image("example/proj1:latest")
                .desiredState(DesiredServer.DesiredState.RUNNING)
                .port(25566)
                .containerName("mc-proj1")
                .build();

        ReconcileResult result = reconciler.reconcileOne(server);

        assertEquals(ReconcileResult.ALREADY_SATISFIED, result);
        assertTrue(docker.runCalls.isEmpty(), "a live container must never be torn down over a bad inspect");
        assertTrue(docker.running.contains("mc-proj1"));
    }

    @Test
    void aRunThatKeepsFailingStillCountsTowardsTheLimit() throws Exception {
        FakeContainerRuntime docker = new FakeContainerRuntime();
        FakeAgentBackendClient backend = new FakeAgentBackendClient();
        JsonStatusRepository statusStore = new JsonStatusRepository();
        Reconciler reconciler = ready(backend, docker, statusStore);
        DesiredServer server = DesiredServers.aServer()
                .id("srv1")
                .clientProjectId("proj1")
                .image("example/proj1:latest")
                .desiredState(DesiredServer.DesiredState.RUNNING)
                .port(25566)
                .containerName("mc-proj1")
                .build();

        for (int tick = 0; tick < 5; tick++) {
            docker.failNextRun = true;
            assertEquals(ReconcileResult.FAILED, reconciler.reconcileOne(server));
        }

        assertEquals(5, statusStore.get("srv1").attempts());
        assertEquals(ReconcileResult.MAX_ATTEMPTS_REACHED, reconciler.reconcileOne(server));
        assertTrue(docker.running.isEmpty());
    }

    @Test
    void startupTicksDoNotEatIntoStartAttempts() {
        JsonStatusRepository statusStore = new JsonStatusRepository();
        statusStore.update(
                "srv1", new marmot.domain.status.ServerStatus(RunState.RUNNING, 3, null, 7));

        assertEquals(3, statusStore.get("srv1").attempts());
        assertEquals(7, statusStore.get("srv1").startupTicks());
    }

    @Test
    void givesUpAfterMaxAttempts() throws Exception {
        FakeContainerRuntime docker = new FakeContainerRuntime();
        FakeAgentBackendClient backend = new FakeAgentBackendClient();
        JsonStatusRepository statusStore = new JsonStatusRepository();

        statusStore.update("srv1", new marmot.domain.status.ServerStatus(RunState.FAILED, 5));
        Reconciler reconciler = ready(backend, docker, statusStore);

        DesiredServer server = DesiredServers.aServer()
                .id("srv1")
                .clientProjectId("proj1")
                .image("example/proj1:latest")
                .desiredState(DesiredServer.DesiredState.RUNNING)
                .port(25566)
                .containerName("mc-proj1")
                .build();

        ReconcileResult result = reconciler.reconcileOne(server);

        assertEquals(ReconcileResult.MAX_ATTEMPTS_REACHED, result);
        assertTrue(docker.running.isEmpty());
        assertEquals(RunState.FAILED, backend.reportedStates.get("srv1"));
    }

    @Test
    void reportsFailedWhenDockerRunThrows() throws Exception {
        FakeContainerRuntime docker = new FakeContainerRuntime();
        docker.failNextRun = true;
        FakeAgentBackendClient backend = new FakeAgentBackendClient();
        Reconciler reconciler = ready(backend, docker, new JsonStatusRepository());

        DesiredServer server = DesiredServers.aServer()
                .id("srv1")
                .clientProjectId("proj1")
                .image("example/proj1:latest")
                .desiredState(DesiredServer.DesiredState.RUNNING)
                .port(25566)
                .containerName("mc-proj1")
                .build();

        ReconcileResult result = reconciler.reconcileOne(server);

        assertEquals(ReconcileResult.FAILED, result);
        assertEquals(RunState.FAILED, backend.reportedStates.get("srv1"));
    }

    @Test
    void stopsAndFailsARunningContainerThatIsCrashLooping() throws Exception {
        FakeContainerRuntime docker = new FakeContainerRuntime();
        docker.running.add("mc-proj1");
        docker.existing.add("mc-proj1");
        FakeAgentBackendClient backend = new FakeAgentBackendClient();
        Reconciler reconciler = ready(backend, docker, new JsonStatusRepository());

        DesiredServer server = DesiredServers.aServer()
                .id("srv1")
                .clientProjectId("proj1")
                .image("example/proj1:latest")
                .desiredState(DesiredServer.DesiredState.RUNNING)
                .port(25566)
                .containerName("mc-proj1")
                .build();

        reconciler.reconcileOne(server);
        docker.restartCounts.put("mc-proj1", 5);
        ReconcileResult result = reconciler.reconcileOne(server);

        assertEquals(ReconcileResult.CRASH_LOOPING, result);
        assertTrue(docker.running.isEmpty());
        assertEquals(RunState.FAILED, backend.reportedStates.get("srv1"));
    }

    @Test
    void restartsSpreadOverWeeksAreNotACrashLoop() throws Exception {
        FakeContainerRuntime docker = new FakeContainerRuntime();
        docker.running.add("mc-proj1");
        docker.existing.add("mc-proj1");
        AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2026-10-14T12:00:00Z"));
        Reconciler reconciler = Reconciler.builder(
                        new FakeAgentBackendClient(),
                        docker,
                        new JsonStatusRepository(),
                        NODE_ID,
                        TestDirectories.under(root))
                .readiness(port -> true)
                .restartWindow(new RestartWindow(clockOf(now)))
                .build();
        DesiredServer server = DesiredServers.aServer()
                .id("srv1")
                .clientProjectId("proj1")
                .image("example/proj1:latest")
                .desiredState(DesiredServer.DesiredState.RUNNING)
                .port(25566)
                .containerName("mc-proj1")
                .build();

        for (int restart = 1; restart <= 8; restart++) {
            docker.restartCounts.put("mc-proj1", restart);
            now.set(now.get().plus(Duration.ofDays(3)));

            assertEquals(
                    ReconcileResult.ALREADY_SATISFIED,
                    reconciler.reconcileOne(server),
                    "restart " + restart + " came days after the last one");
        }
        assertTrue(docker.isRunning("mc-proj1"));
    }

    @Test
    void aContainerThatAlreadyCountsManyRestartsSurvivesTheAgentStarting() throws Exception {
        FakeContainerRuntime docker = new FakeContainerRuntime();
        docker.running.add("mc-proj1");
        docker.existing.add("mc-proj1");
        docker.restartCounts.put("mc-proj1", 40);
        Reconciler reconciler = ready(new FakeAgentBackendClient(), docker, new JsonStatusRepository());
        DesiredServer server = DesiredServers.aServer()
                .id("srv1")
                .clientProjectId("proj1")
                .image("example/proj1:latest")
                .desiredState(DesiredServer.DesiredState.RUNNING)
                .port(25566)
                .containerName("mc-proj1")
                .build();

        assertEquals(ReconcileResult.ALREADY_SATISFIED, reconciler.reconcileOne(server));
        assertTrue(docker.isRunning("mc-proj1"));
    }

    @Test
    void aFrozenSpareIsNotAskedWhetherItIsReady() throws Exception {
        FakeContainerRuntime docker = new FakeContainerRuntime();
        docker.running.add("race-1");
        docker.existing.add("race-1");
        docker.paused.add("race-1");
        FakeAgentBackendClient backend = new FakeAgentBackendClient();
        Reconciler reconciler = Reconciler.builder(
                        backend, docker, new JsonStatusRepository(), NODE_ID, TestDirectories.under(root))
                .readiness(port -> false)
                .build();
        DesiredServer server = spare();

        assertEquals(ReconcileResult.STANDBY, reconciler.reconcileOne(server));
        assertEquals(RunState.RUNNING, backend.reportedStates.get("srv1"));
    }

    @Test
    void aSpareIsOnlyFrozenOnceItAnswers() throws Exception {
        FakeContainerRuntime docker = new FakeContainerRuntime();
        docker.running.add("race-1");
        docker.existing.add("race-1");
        AtomicBoolean answers = new AtomicBoolean(false);
        Reconciler reconciler = Reconciler.builder(
                        new FakeAgentBackendClient(),
                        docker,
                        new JsonStatusRepository(),
                        NODE_ID,
                        TestDirectories.under(root))
                .readiness(port -> answers.get())
                .build();
        DesiredServer server = spare();

        assertEquals(ReconcileResult.STARTING, reconciler.reconcileOne(server));
        assertFalse(docker.paused.contains("race-1"), "still booting, freezing it now would freeze the boot");

        answers.set(true);
        assertEquals(ReconcileResult.STANDBY, reconciler.reconcileOne(server));
        assertTrue(docker.paused.contains("race-1"));
    }

    @Test
    void aServerThatAnsweredOnceIsLeftToTheHangWatch() throws Exception {
        FakeContainerRuntime docker = new FakeContainerRuntime();
        docker.running.add("mc-proj1");
        docker.existing.add("mc-proj1");
        AtomicBoolean answers = new AtomicBoolean(true);
        AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2026-10-14T12:00:00Z"));
        Reconciler reconciler = Reconciler.builder(
                        new FakeAgentBackendClient(),
                        docker,
                        new JsonStatusRepository(),
                        NODE_ID,
                        TestDirectories.under(root))
                .readiness(port -> answers.get())
                .hangWatch(new HangProbe(probed -> answers.get(), clockOf(now)))
                .build();
        DesiredServer server = DesiredServers.aServer()
                .id("srv1")
                .clientProjectId("proj1")
                .image("example/proj1:latest")
                .desiredState(DesiredServer.DesiredState.RUNNING)
                .port(25566)
                .containerName("mc-proj1")
                .rconPort(25576)
                .rconPassword("rcon-pass")
                .build();

        assertEquals(ReconcileResult.ALREADY_SATISFIED, reconciler.reconcileOne(server));
        answers.set(false);
        now.set(now.get().plus(Duration.ofMinutes(2)));
        assertEquals(ReconcileResult.ALREADY_SATISFIED, reconciler.reconcileOne(server));
        now.set(now.get().plus(Duration.ofMinutes(3)));

        assertEquals(ReconcileResult.HUNG, reconciler.reconcileOne(server));
    }

    private static DesiredServer spare() {
        return DesiredServers.aServer()
                .id("srv1")
                .clientProjectId("race")
                .image("example/race:latest")
                .desiredState(DesiredServer.DesiredState.RUNNING)
                .port(25566)
                .containerName("race-1")
                .version("26.2")
                .memoryMb(2048)
                .template("race")
                .standby(true)
                .build();
    }

    private static Clock clockOf(AtomicReference<Instant> now) {
        return new Clock() {
            @Override
            public ZoneId getZone() {
                return ZoneOffset.UTC;
            }

            @Override
            public Clock withZone(ZoneId zone) {
                return this;
            }

            @Override
            public Instant instant() {
                return now.get();
            }
        };
    }

    @Test
    void aServerThatStopsAnsweringIsRestartedAndReported() throws Exception {
        FakeContainerRuntime docker = new FakeContainerRuntime();
        docker.running.add("mc-proj1");
        docker.existing.add("mc-proj1");
        docker.containerLogs.put("mc-proj1", "Server thread dump");
        FakeAgentBackendClient backend = new FakeAgentBackendClient();
        java.util.concurrent.atomic.AtomicBoolean answers = new java.util.concurrent.atomic.AtomicBoolean(true);
        java.util.concurrent.atomic.AtomicReference<java.time.Instant> now =
                new java.util.concurrent.atomic.AtomicReference<>(java.time.Instant.parse("2026-10-14T12:00:00Z"));
        Reconciler reconciler = ready(
                backend,
                docker,
                new JsonStatusRepository(),
                new DefaultRconConnector(Duration.ofSeconds(5)),
                Duration.ofSeconds(10),
                new HangProbe(probed -> answers.get(), new java.time.Clock() {
                    @Override
                    public java.time.ZoneId getZone() {
                        return java.time.ZoneOffset.UTC;
                    }

                    @Override
                    public java.time.Clock withZone(java.time.ZoneId zone) {
                        return this;
                    }

                    @Override
                    public java.time.Instant instant() {
                        return now.get();
                    }
                }));
        DesiredServer server = DesiredServers.aServer()
                .id("srv1")
                .clientProjectId("proj1")
                .image("example/proj1:latest")
                .desiredState(DesiredServer.DesiredState.RUNNING)
                .port(25566)
                .containerName("mc-proj1")
                .rconPort(25576)
                .rconPassword("rcon-pass")
                .build();

        assertEquals(ReconcileResult.ALREADY_SATISFIED, reconciler.reconcileOne(server));
        answers.set(false);
        assertEquals(ReconcileResult.ALREADY_SATISFIED, reconciler.reconcileOne(server));
        now.set(now.get().plus(HangProbe.LIMIT));

        assertEquals(ReconcileResult.HUNG, reconciler.reconcileOne(server));
        assertFalse(docker.existing.contains("mc-proj1"));
        assertEquals(RunState.FAILED, backend.reportedStates.get("srv1"));
        assertTrue(backend.reportedMessages.get("srv1").startsWith("Stopped answering for 3 minutes"));
        assertTrue(backend.reportedMessages.get("srv1").contains("Server thread dump"));

        assertEquals(ReconcileResult.STARTED, reconciler.reconcileOne(server));
    }

    @Test
    void aCrashLoopingServerDoesNotRestartFromZeroOnTheNextTick() throws Exception {
        FakeContainerRuntime docker = new FakeContainerRuntime();
        docker.running.add("mc-proj1");
        docker.existing.add("mc-proj1");
        FakeAgentBackendClient backend = new FakeAgentBackendClient();
        JsonStatusRepository statusStore = new JsonStatusRepository();
        Reconciler reconciler = ready(backend, docker, statusStore);

        DesiredServer server = DesiredServers.aServer()
                .id("srv1")
                .clientProjectId("proj1")
                .image("example/proj1:latest")
                .desiredState(DesiredServer.DesiredState.RUNNING)
                .port(25566)
                .containerName("mc-proj1")
                .build();

        reconciler.reconcileOne(server);
        docker.restartCounts.put("mc-proj1", 5);
        reconciler.reconcileOne(server);

        ReconcileResult result = reconciler.reconcileOne(server);

        assertEquals(ReconcileResult.MAX_ATTEMPTS_REACHED, result);
        assertTrue(docker.running.isEmpty());
    }

    @Test
    void warnsViaRconBeforeStoppingAServerWithRconConfigured() throws Exception {
        FakeContainerRuntime docker = new FakeContainerRuntime();
        docker.running.add("mc-proj1");
        docker.existing.add("mc-proj1");
        FakeAgentBackendClient backend = new FakeAgentBackendClient();
        FakeRconConnector rcon = new FakeRconConnector();
        Reconciler reconciler = ready(backend, docker, new JsonStatusRepository(), rcon, Duration.ofMillis(1));

        DesiredServer server = DesiredServers.aServer()
                .id("srv1")
                .clientProjectId("proj1")
                .image("example/proj1:latest")
                .desiredState(DesiredServer.DesiredState.STOPPED)
                .port(25566)
                .containerName("mc-proj1")
                .rconPort(25576)
                .rconPassword("rcon-pass")
                .build();

        ReconcileResult result = reconciler.reconcileOne(server);

        assertEquals(ReconcileResult.STOPPED, result);
        assertTrue(docker.running.isEmpty());
        assertEquals(List.of("list", "save-all flush"), rcon.commandsSent);
        assertEquals("127.0.0.1:25576", rcon.connectedTo.get(0));
    }

    @Test
    void skipsRconWhenNotConfiguredForTheServer() throws Exception {
        FakeContainerRuntime docker = new FakeContainerRuntime();
        docker.running.add("mc-proj1");
        docker.existing.add("mc-proj1");
        FakeAgentBackendClient backend = new FakeAgentBackendClient();
        FakeRconConnector rcon = new FakeRconConnector();
        Reconciler reconciler = ready(backend, docker, new JsonStatusRepository(), rcon, Duration.ofMillis(1));

        DesiredServer server = DesiredServers.aServer()
                .id("srv1")
                .clientProjectId("proj1")
                .image("example/proj1:latest")
                .desiredState(DesiredServer.DesiredState.STOPPED)
                .port(25566)
                .containerName("mc-proj1")
                .build();

        ReconcileResult result = reconciler.reconcileOne(server);

        assertEquals(ReconcileResult.STOPPED, result);
        assertTrue(docker.running.isEmpty());
        assertTrue(rcon.commandsSent.isEmpty());
    }

    @Test
    void aFailedRconConnectionStillLetsTheStopThroughInstead() throws Exception {
        FakeContainerRuntime docker = new FakeContainerRuntime();
        docker.running.add("mc-proj1");
        docker.existing.add("mc-proj1");
        FakeAgentBackendClient backend = new FakeAgentBackendClient();
        FakeRconConnector rcon = new FakeRconConnector();
        rcon.failConnect = true;
        Reconciler reconciler = ready(backend, docker, new JsonStatusRepository(), rcon, Duration.ofMillis(1));

        DesiredServer server = DesiredServers.aServer()
                .id("srv1")
                .clientProjectId("proj1")
                .image("example/proj1:latest")
                .desiredState(DesiredServer.DesiredState.STOPPED)
                .port(25566)
                .containerName("mc-proj1")
                .rconPort(25576)
                .rconPassword("rcon-pass")
                .build();

        ReconcileResult result = reconciler.reconcileOne(server);

        assertEquals(ReconcileResult.STOPPED, result);
        assertTrue(docker.running.isEmpty());
        assertFalse(docker.existing.contains("mc-proj1"));
    }

    @Test
    void givingUpAfterMaxAttemptsCarriesForwardTheLastFailedAttemptsLogs() throws Exception {
        FakeContainerRuntime docker = new FakeContainerRuntime();

        docker.existing.add("mc-proj1");
        docker.containerLogs.put("mc-proj1", "Exception: could not bind to port 25566");
        FakeAgentBackendClient backend = new FakeAgentBackendClient();
        JsonStatusRepository statusStore = new JsonStatusRepository();

        statusStore.update("srv1", new marmot.domain.status.ServerStatus(RunState.RUNNING, 4));
        Reconciler reconciler = ready(backend, docker, statusStore);

        DesiredServer server = DesiredServers.aServer()
                .id("srv1")
                .clientProjectId("proj1")
                .image("example/proj1:latest")
                .desiredState(DesiredServer.DesiredState.RUNNING)
                .port(25566)
                .containerName("mc-proj1")
                .build();

        ReconcileResult firstTick = reconciler.reconcileOne(server);
        assertEquals(ReconcileResult.STARTED, firstTick);

        docker.running.remove("mc-proj1");
        docker.existing.remove("mc-proj1");

        ReconcileResult secondTick = reconciler.reconcileOne(server);

        assertEquals(ReconcileResult.MAX_ATTEMPTS_REACHED, secondTick);
        assertEquals(RunState.FAILED, backend.reportedStates.get("srv1"));
        assertEquals("Exception: could not bind to port 25566", backend.reportedMessages.get("srv1"));
    }

    @Test
    void cleansUpStaleContainerBeforeRetrying() throws Exception {
        FakeContainerRuntime docker = new FakeContainerRuntime();

        docker.existing.add("mc-proj1");
        FakeAgentBackendClient backend = new FakeAgentBackendClient();
        Reconciler reconciler = ready(backend, docker, new JsonStatusRepository());

        DesiredServer server = DesiredServers.aServer()
                .id("srv1")
                .clientProjectId("proj1")
                .image("example/proj1:latest")
                .desiredState(DesiredServer.DesiredState.RUNNING)
                .port(25566)
                .containerName("mc-proj1")
                .build();

        ReconcileResult result = reconciler.reconcileOne(server);

        assertEquals(ReconcileResult.STARTED, result);
        assertTrue(docker.isRunning("mc-proj1"));
    }

    @Test
    void tickBatchesStatsIntoOneCallForEveryRunningServerInsteadOfOnePerServer() throws Exception {
        FakeContainerRuntime docker = new FakeContainerRuntime();
        docker.running.add("mc-proj1");
        docker.existing.add("mc-proj1");
        docker.running.add("mc-proj2");
        docker.existing.add("mc-proj2");
        docker.stats.put("mc-proj1", new ContainerStats(10.0, 512, 1024));
        docker.stats.put("mc-proj2", new ContainerStats(20.0, 768, 1024));

        FakeAgentBackendClient backend = new FakeAgentBackendClient();
        backend.desiredServers.add(DesiredServers.aServer()
                .id("srv1")
                .clientProjectId("proj1")
                .image("example/proj1:latest")
                .desiredState(DesiredServer.DesiredState.RUNNING)
                .port(25566)
                .containerName("mc-proj1")
                .build());
        backend.desiredServers.add(DesiredServers.aServer()
                .id("srv2")
                .clientProjectId("proj2")
                .image("example/proj2:latest")
                .desiredState(DesiredServer.DesiredState.RUNNING)
                .port(25567)
                .containerName("mc-proj2")
                .build());

        Reconciler reconciler = ready(backend, docker, new JsonStatusRepository());
        reconciler.tick();

        assertEquals(1, docker.statsCalls.size());
        assertEquals(Set.of("mc-proj1", "mc-proj2"), Set.copyOf(docker.statsCalls.get(0)));
    }

    @Test
    void tickSkipsTheStatsCallEntirelyWhenNothingIsRunning() throws Exception {
        FakeContainerRuntime docker = new FakeContainerRuntime();
        FakeAgentBackendClient backend = new FakeAgentBackendClient();
        backend.desiredServers.add(DesiredServers.aServer()
                .id("srv1")
                .clientProjectId("proj1")
                .image("example/proj1:latest")
                .desiredState(DesiredServer.DesiredState.STOPPED)
                .port(25566)
                .containerName("mc-proj1")
                .build());

        Reconciler reconciler = ready(backend, docker, new JsonStatusRepository());
        reconciler.tick();

        assertTrue(docker.statsCalls.isEmpty());
    }

    @Test
    void tickInspectsEveryContainerInOneCall() throws Exception {
        FakeContainerRuntime docker = new FakeContainerRuntime();
        docker.running.add("mc-proj1");
        docker.existing.add("mc-proj1");
        FakeAgentBackendClient backend = new FakeAgentBackendClient();
        backend.desiredServers.add(DesiredServers.aServer()
                .id("srv1")
                .clientProjectId("proj1")
                .image("example/proj1:latest")
                .desiredState(DesiredServer.DesiredState.RUNNING)
                .port(25566)
                .containerName("mc-proj1")
                .build());
        backend.desiredServers.add(DesiredServers.aServer()
                .id("srv2")
                .clientProjectId("proj2")
                .image("example/proj2:latest")
                .desiredState(DesiredServer.DesiredState.RUNNING)
                .port(25567)
                .containerName("mc-proj2")
                .build());

        Reconciler reconciler = ready(backend, docker, new JsonStatusRepository());
        reconciler.tick();

        assertEquals(1, docker.inspectAllCalls.size());
        assertEquals(List.of("mc-proj1", "mc-proj2"), docker.inspectAllCalls.get(0));
    }

    @Test
    void tickDoesNothingAtAllWhenDockerCannotBeInspected() throws Exception {
        FakeContainerRuntime docker = new FakeContainerRuntime();
        docker.running.add("mc-proj1");
        docker.existing.add("mc-proj1");
        docker.failNextInspectAll = true;

        FakeAgentBackendClient backend = new FakeAgentBackendClient();
        backend.desiredServers.add(DesiredServers.aServer()
                .id("srv1")
                .clientProjectId("proj1")
                .image("example/proj1:latest")
                .desiredState(DesiredServer.DesiredState.RUNNING)
                .port(25566)
                .containerName("mc-proj1")
                .build());

        Reconciler reconciler = ready(backend, docker, new JsonStatusRepository());
        reconciler.tick();

        assertTrue(docker.runCalls.isEmpty(), "nothing may be started on a tick Docker did not answer");
        assertTrue(docker.statsCalls.isEmpty());
        assertTrue(backend.reportedStates.isEmpty(), "and nothing may be reported about it either");
    }

    @Test
    void tickListenersRunAfterATickAndSeeTheServersItFound() throws Exception {
        FakeContainerRuntime docker = new FakeContainerRuntime();
        FakeAgentBackendClient backend = new FakeAgentBackendClient();
        backend.desiredServers.add(DesiredServers.aServer()
                .id("srv1")
                .clientProjectId("proj1")
                .image("example/proj1:latest")
                .desiredState(DesiredServer.DesiredState.STOPPED)
                .port(25566)
                .containerName("mc-proj1")
                .build());
        Reconciler reconciler = ready(backend, docker, new JsonStatusRepository());
        List<List<DesiredServer>> seen = new ArrayList<>();
        reconciler.afterTick(() -> seen.add(reconciler.lastKnownServers()));

        reconciler.tick();

        assertEquals(1, seen.size());
        assertEquals("srv1", seen.get(0).get(0).id());
    }
}
