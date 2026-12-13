package marmot.reconcile.assembly;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import marmot.adapter.status.JsonStatusRepository;
import marmot.application.port.in.ReconcileResult;
import marmot.domain.container.ContainerSnapshot;
import marmot.domain.container.ContainerSpec;
import marmot.domain.server.DesiredServer;
import marmot.fake.FakeAgentBackendClient;
import marmot.fake.FakeContainerRuntime;
import marmot.fake.FakeRconConnector;
import marmot.files.TestDirectories;
import marmot.files.directory.ServerDirectories;
import marmot.paper.PaperJars;
import marmot.testdata.DesiredServers;

class RoundRestartTest {
    private static final String NODE_ID = "node-1";

    @Test
    void aRoundThatEndsStartsTheNextOneFromTheTemplate(@TempDir Path root) throws Exception {
        Harness harness = new Harness(root);
        harness.template("world/level.dat", "the starting line");

        harness.reconciler.reconcileOne(harness.server);
        assertEquals("the starting line", harness.runFile("world/level.dat"));

        harness.writeRunFile("world/level.dat", "somebody won");
        harness.docker.running.remove("race-1");
        harness.docker.existing.add("race-1");
        harness.docker.exitCodes.put("race-1", 0);

        ReconcileResult result = harness.reconciler.reconcileOne(harness.server);

        assertEquals(ReconcileResult.STARTED, result);
        assertEquals(
                "the starting line",
                harness.runFile("world/level.dat"),
                "the next round has to begin at the template, not where the last one ended");
    }

    @Test
    void aStaleFinishedSnapshotDoesNotStopTheRoundThatAlreadyStarted(@TempDir Path root) throws Exception {
        Harness harness = new Harness(root);
        harness.template("world/level.dat", "the starting line");
        harness.reconciler.reconcileOne(harness.server);
        harness.writeRunFile("world/level.dat", "the new round is being played");
        int runsBefore = harness.docker.runCalls.size();

        ContainerSnapshot takenBeforeTheRestart = new ContainerSnapshot(true, false, 0, null, 0);
        ReconcileResult result = harness.reconciler.reconcileOne(harness.server, takenBeforeTheRestart);

        assertEquals(ReconcileResult.ALREADY_SATISFIED, result);
        assertTrue(harness.docker.running.contains("race-1"));
        assertEquals(runsBefore, harness.docker.runCalls.size());
        assertEquals("the new round is being played", harness.runFile("world/level.dat"));
    }

    @Test
    void endingRoundsDoesNotCountAsFailing(@TempDir Path root) throws Exception {
        Harness harness = new Harness(root);
        harness.template("world/level.dat", "the starting line");
        harness.reconciler.reconcileOne(harness.server);

        for (int round = 0; round < 8; round++) {
            harness.docker.running.remove("race-1");
            harness.docker.existing.add("race-1");
            harness.docker.exitCodes.put("race-1", 0);

            assertEquals(
                    ReconcileResult.STARTED,
                    harness.reconciler.reconcileOne(harness.server),
                    "round " + (round + 1) + " should still start");
        }
    }

    @Test
    void aRoundStoppedByTheNodeGoingDownResumes(@TempDir Path root) throws Exception {
        Instant booted = Instant.parse("2026-10-31T04:00:00Z");
        Harness harness = new Harness(root);
        harness.reconciler = harness.builder().bootedAt(booted).build();
        harness.template("world/level.dat", "the starting line");
        harness.reconciler.reconcileOne(harness.server);

        harness.writeRunFile("world/level.dat", "half way there");
        harness.docker.running.remove("race-1");
        harness.docker.existing.add("race-1");
        harness.docker.exitCodes.put("race-1", 0);
        harness.docker.finishedAt.put("race-1", booted.minusSeconds(20));

        assertEquals(ReconcileResult.STARTED, harness.reconciler.reconcileOne(harness.server));
        assertEquals("half way there", harness.runFile("world/level.dat"));
    }

    @Test
    void aRoundThatEndsAfterTheBootStillStartsFresh(@TempDir Path root) throws Exception {
        Instant booted = Instant.parse("2026-10-31T04:00:00Z");
        Harness harness = new Harness(root);
        harness.reconciler = harness.builder().bootedAt(booted).build();
        harness.template("world/level.dat", "the starting line");
        harness.reconciler.reconcileOne(harness.server);

        harness.writeRunFile("world/level.dat", "somebody won");
        harness.docker.running.remove("race-1");
        harness.docker.existing.add("race-1");
        harness.docker.exitCodes.put("race-1", 0);
        harness.docker.finishedAt.put("race-1", booted.plusSeconds(3600));

        assertEquals(ReconcileResult.STARTED, harness.reconciler.reconcileOne(harness.server));
        assertEquals("the starting line", harness.runFile("world/level.dat"));
    }

    @Test
    void aContainerOnlyDockerPsSeesIsNotTakenForAFinishedRound(@TempDir Path root) throws Exception {
        Harness harness = new Harness(root);
        harness.template("world/level.dat", "the starting line");
        harness.reconciler.reconcileOne(harness.server);

        harness.writeRunFile("world/level.dat", "crash evidence");
        harness.docker.running.remove("race-1");
        harness.docker.existing.add("race-1");

        harness.reconciler.reconcileOne(harness.server, ContainerSnapshot.MISSING);

        assertEquals("crash evidence", harness.runFile("world/level.dat"));
    }

    @Test
    void aCrashKeepsItsWorldAndIsNotTreatedAsARound(@TempDir Path root) throws Exception {
        Harness harness = new Harness(root);
        harness.template("world/level.dat", "the starting line");
        harness.reconciler.reconcileOne(harness.server);
        harness.writeRunFile("world/level.dat", "what it looked like when it died");

        harness.docker.running.remove("race-1");
        harness.docker.existing.add("race-1");
        harness.docker.exitCodes.put("race-1", 1);

        harness.reconciler.reconcileOne(harness.server);

        assertEquals("what it looked like when it died", harness.runFile("world/level.dat"));
    }

    @Test
    void aStaticServerThatStopsIsNotRecycled(@TempDir Path root) throws Exception {
        Harness harness = new Harness(root);
        DesiredServer staticServer = DesiredServers.aServer()
                .id("id-static")
                .clientProjectId("p")
                .image("img")
                .desiredState(DesiredServer.DesiredState.RUNNING)
                .port(25565)
                .containerName("lobby-1")
                .version("26.2")
                .memoryMb(2048)
                .build();

        Files.createDirectories(root.resolve("servers/lobby-1"));
        Files.writeString(root.resolve("servers/lobby-1/level.dat"), "years of building");

        harness.docker.existing.add("lobby-1");
        harness.docker.exitCodes.put("lobby-1", 0);
        harness.reconciler.reconcileOne(staticServer);

        assertEquals("years of building", Files.readString(root.resolve("servers/lobby-1/level.dat")));
    }

    @Test
    void aRoundStartsFromTheCachedPaperJar(@TempDir Path root) throws Exception {
        Harness harness = new Harness(root);
        harness.template("world/level.dat", "the starting line");
        List<String> asked = new ArrayList<>();
        harness.usePaperJars(new PaperJars(root.resolve("cache"), new FixedSource(asked)));

        harness.reconciler.reconcileOne(harness.server);

        assertEquals(List.of("26.2"), asked);
        assertEquals(
                root.resolve("cache/paper-26.2-41.jar").toString(),
                harness.docker.runSpecs.get(0).paperJar());
    }

    @Test
    void aStaticServerKeepsDownloadingPaperItself(@TempDir Path root) throws Exception {
        Harness harness = new Harness(root);
        List<String> asked = new ArrayList<>();
        harness.usePaperJars(new PaperJars(root.resolve("cache"), new FixedSource(asked)));
        DesiredServer staticServer = DesiredServers.aServer()
                .id("id-static")
                .clientProjectId("p")
                .image("img")
                .desiredState(DesiredServer.DesiredState.RUNNING)
                .port(25565)
                .containerName("lobby-1")
                .version("26.2")
                .memoryMb(2048)
                .build();
        Files.createDirectories(root.resolve("servers/lobby-1"));

        harness.reconciler.reconcileOne(staticServer);

        assertTrue(asked.isEmpty());
        assertEquals("", harness.docker.runSpecs.get(0).paperJar());
    }

    private record FixedSource(List<String> asked) implements PaperJars.Source {
        @Override
        public PaperJars.Build latest(String version) {
            asked.add(version);
            return new PaperJars.Build(version, 41, "paper-" + version + "-41.jar", "https://example.invalid", "");
        }

        @Override
        public void download(PaperJars.Build build, Path target) throws java.io.IOException {
            Files.writeString(target, "paper");
        }
    }

    @Test
    void aRoundThatEndsIsReplacedAsSoonAsDockerSaysSo(@TempDir Path root) throws Exception {
        Harness harness = new Harness(root);
        harness.template("world/level.dat", "the starting line");
        harness.reconciler.reconcileOne(harness.server);
        harness.knowAbout(harness.server);

        harness.docker.running.remove("race-1");
        harness.docker.existing.add("race-1");
        harness.docker.exitCodes.put("race-1", 0);
        harness.reconciler.containerDied("race-1");

        assertEquals(2, harness.docker.runCalls.size(), "the next round should start without waiting for a tick");
    }

    @Test
    void aStaticServerIsLeftToDockersOwnRestart(@TempDir Path root) throws Exception {
        Harness harness = new Harness(root);
        DesiredServer staticServer = DesiredServers.aServer()
                .id("id-static")
                .clientProjectId("p")
                .image("img")
                .desiredState(DesiredServer.DesiredState.RUNNING)
                .port(25565)
                .containerName("lobby-1")
                .version("26.2")
                .memoryMb(2048)
                .build();
        Files.createDirectories(root.resolve("servers/lobby-1"));
        harness.knowAbout(staticServer);
        harness.docker.running.remove("lobby-1");
        int runsBefore = harness.docker.runCalls.size();

        harness.reconciler.containerDied("lobby-1");

        assertEquals(runsBefore, harness.docker.runCalls.size());
    }

    @Test
    void aRestartThatRemovesTheContainerKeepsTheRound(@TempDir Path root) throws Exception {
        Harness harness = new Harness(root);
        harness.template("world/level.dat", "the starting line");
        harness.reconciler.reconcileOne(harness.server);
        harness.knowAbout(harness.server);
        harness.writeRunFile("world/level.dat", "halfway through");

        harness.docker.stopAndRemove("race-1");
        harness.reconciler.containerDied("race-1");

        assertEquals("halfway through", harness.runFile("world/level.dat"));
        assertTrue(harness.docker.isRunning("race-1"));
    }

    @Test
    void theTemplateIsNotPartOfTheFingerprint() {
        ContainerSpec withTemplate = new ContainerSpec(
                "race-1",
                "img",
                25700,
                25565,
                0,
                null,
                "PAPER",
                "26.2",
                false,
                "/var/lib/marmot/run/race-1",
                2048,
                Map.of(),
                "race");
        ContainerSpec without = new ContainerSpec(
                "race-1",
                "img",
                25700,
                25565,
                0,
                null,
                "PAPER",
                "26.2",
                false,
                "/var/lib/marmot/run/race-1",
                2048,
                Map.of(),
                "");

        assertEquals(without.fingerprint(), withTemplate.fingerprint());
    }

    private static final class Harness {
        private final Path root;
        private final FakeContainerRuntime docker = new FakeContainerRuntime();
        private final FakeAgentBackendClient backend = new FakeAgentBackendClient();
        private final ServerDirectories directories;
        private Reconciler reconciler;
        private final DesiredServer server = DesiredServers.aServer()
                .id("id-race")
                .clientProjectId("p")
                .image("img")
                .desiredState(DesiredServer.DesiredState.RUNNING)
                .port(25700)
                .containerName("race-1")
                .version("26.2")
                .memoryMb(2048)
                .template("race")
                .build();

        Harness(Path root) {
            this.root = root;
            this.directories = TestDirectories.under(root);
            this.reconciler = builder().build();
        }

        Reconciler.Builder builder() {
            return Reconciler.builder(backend, docker, new JsonStatusRepository(), NODE_ID, directories)
                    .rcon(new FakeRconConnector())
                    .drainWait(Duration.ZERO)
                    .readiness(port -> true)
                    .eventSettle(Duration.ZERO);
        }

        void knowAbout(DesiredServer known) {
            backend.desiredServers.add(known);
            reconciler.tick();
        }

        void usePaperJars(PaperJars jars) {
            this.reconciler = builder().paperJars(jars).build();
        }

        void template(String relativePath, String content) throws Exception {
            write(root.resolve("templates/race/" + relativePath), content);
        }

        void writeRunFile(String relativePath, String content) throws Exception {
            write(root.resolve("run/race-1/" + relativePath), content);
        }

        String runFile(String relativePath) throws Exception {
            return Files.readString(root.resolve("run/race-1/" + relativePath));
        }

        private static void write(Path file, String content) throws Exception {
            Files.createDirectories(file.getParent());
            Files.writeString(file, content);
        }
    }
}
