package marmot.reconcile.assembly;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import marmot.adapter.status.JsonStatusRepository;
import marmot.application.port.in.ReconcileResult;
import marmot.domain.server.DesiredServer;
import marmot.domain.status.RunState;
import marmot.fake.FakeAgentBackendClient;
import marmot.fake.FakeContainerRuntime;
import marmot.fake.FakeRconConnector;
import marmot.files.TestDirectories;
import marmot.testdata.DesiredServers;

class PreparedRoundTest {
    private static DesiredServer round(boolean prepared, DesiredServer.DesiredState state) {
        return DesiredServers.aServer()
                .id("srv1")
                .clientProjectId("proj1")
                .image("img")
                .desiredState(state)
                .port(25700)
                .containerName("race-1")
                .version("26.2")
                .memoryMb(2048)
                .template("race")
                .prepared(prepared)
                .build();
    }

    private static Reconciler reconciler(Path root, FakeAgentBackendClient backend, FakeContainerRuntime docker) {
        return Reconciler.builder(backend, docker, new JsonStatusRepository(), "node-1", TestDirectories.under(root))
                .rcon(new FakeRconConnector())
                .drainWait(Duration.ZERO)
                .readiness(port -> true)
                .eventSettle(Duration.ZERO)
                .build();
    }

    private static void template(Path root) throws Exception {
        Path level = root.resolve("templates/race/world/level.dat");
        Files.createDirectories(level.getParent());
        Files.writeString(level, "the starting line");
    }

    @Test
    void aPreparedRoundHasItsFilesButNoContainer(@TempDir Path root) throws Exception {
        template(root);
        FakeContainerRuntime docker = new FakeContainerRuntime();
        FakeAgentBackendClient backend = new FakeAgentBackendClient();

        ReconcileResult result =
                reconciler(root, backend, docker).reconcileOne(round(true, DesiredServer.DesiredState.RUNNING));

        assertEquals(ReconcileResult.PREPARED, result);
        assertEquals("the starting line", Files.readString(root.resolve("run/race-1/world/level.dat")));
        assertTrue(docker.runCalls.isEmpty());
        assertEquals(RunState.STOPPED, backend.reportedStates.get("srv1"));
    }

    @Test
    void aPreparedRoundStartsFromItsFilesWhenNeeded(@TempDir Path root) throws Exception {
        template(root);
        FakeContainerRuntime docker = new FakeContainerRuntime();
        Reconciler reconciler = reconciler(root, new FakeAgentBackendClient(), docker);
        reconciler.reconcileOne(round(true, DesiredServer.DesiredState.RUNNING));

        ReconcileResult result = reconciler.reconcileOne(round(false, DesiredServer.DesiredState.RUNNING));

        assertEquals(ReconcileResult.STARTED, result);
        assertEquals(List.of("race-1"), docker.runCalls);
        assertEquals("the starting line", Files.readString(root.resolve("run/race-1/world/level.dat")));
    }

    @Test
    void aPreparedRoundThatIsStoppedLeavesNothingBehind(@TempDir Path root) throws Exception {
        template(root);
        FakeContainerRuntime docker = new FakeContainerRuntime();
        Reconciler reconciler = reconciler(root, new FakeAgentBackendClient(), docker);
        reconciler.reconcileOne(round(true, DesiredServer.DesiredState.RUNNING));

        ReconcileResult result = reconciler.reconcileOne(round(true, DesiredServer.DesiredState.STOPPED));

        assertEquals(ReconcileResult.STOPPED, result);
        assertFalse(Files.exists(root.resolve("run/race-1")));
    }
}
