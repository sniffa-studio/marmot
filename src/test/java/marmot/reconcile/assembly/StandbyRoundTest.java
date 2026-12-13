package marmot.reconcile.assembly;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import marmot.adapter.status.JsonStatusRepository;
import marmot.application.port.in.ReconcileResult;
import marmot.domain.server.DesiredServer;
import marmot.domain.status.RunState;
import marmot.fake.FakeAgentBackendClient;
import marmot.fake.FakeContainerRuntime;
import marmot.files.TestDirectories;
import marmot.testdata.DesiredServers;

class StandbyRoundTest {
    private static DesiredServer round(boolean standby, DesiredServer.DesiredState state) {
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
                .standby(standby)
                .build();
    }

    @TempDir
    Path root;

    private Reconciler reconciler(FakeAgentBackendClient backend, FakeContainerRuntime docker) {
        return Reconciler.builder(backend, docker, new JsonStatusRepository(), "node-1", TestDirectories.under(root))
                .readiness(port -> true)
                .build();
    }

    @Test
    void aReadySpareIsFrozen() throws Exception {
        FakeContainerRuntime docker = new FakeContainerRuntime();
        docker.running.add("race-1");
        docker.existing.add("race-1");
        FakeAgentBackendClient backend = new FakeAgentBackendClient();

        ReconcileResult result =
                reconciler(backend, docker).reconcileOne(round(true, DesiredServer.DesiredState.RUNNING));

        assertEquals(ReconcileResult.STANDBY, result);
        assertTrue(docker.paused.contains("race-1"));
        assertEquals(RunState.RUNNING, backend.reportedStates.get("srv1"));
    }

    @Test
    void aSpareThatIsNeededIsThawed() throws Exception {
        FakeContainerRuntime docker = new FakeContainerRuntime();
        docker.running.add("race-1");
        docker.existing.add("race-1");
        docker.paused.add("race-1");

        ReconcileResult result = reconciler(new FakeAgentBackendClient(), docker)
                .reconcileOne(round(false, DesiredServer.DesiredState.RUNNING));

        assertEquals(ReconcileResult.ALREADY_SATISFIED, result);
        assertFalse(docker.paused.contains("race-1"));
    }

    @Test
    void aFrozenSpareCanBeStopped() throws Exception {
        FakeContainerRuntime docker = new FakeContainerRuntime();
        docker.running.add("race-1");
        docker.existing.add("race-1");
        docker.paused.add("race-1");

        ReconcileResult result = reconciler(new FakeAgentBackendClient(), docker)
                .reconcileOne(round(true, DesiredServer.DesiredState.STOPPED));

        assertEquals(ReconcileResult.STOPPED, result);
        assertFalse(docker.existing.contains("race-1"));
    }
}
