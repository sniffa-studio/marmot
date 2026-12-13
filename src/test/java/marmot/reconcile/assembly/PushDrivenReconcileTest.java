package marmot.reconcile.assembly;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import marmot.adapter.status.JsonStatusRepository;
import marmot.domain.server.DesiredServer;
import marmot.fake.FakeAgentBackendClient;
import marmot.fake.FakeContainerRuntime;
import marmot.files.TestDirectories;
import marmot.testdata.DesiredServers;

class PushDrivenReconcileTest {
    @TempDir
    Path root;

    private Reconciler reconciler(FakeAgentBackendClient backend, FakeContainerRuntime docker) {
        return Reconciler.builder(backend, docker, new JsonStatusRepository(), "node-1", TestDirectories.under(root))
                .readiness(port -> true)
                .discoverEvery(Duration.ofMinutes(1))
                .reportRepeatEvery(Duration.ofMinutes(1))
                .build();
    }

    @Test
    void theServerListIsOnlyFetchedAgainAfterAChange() {
        FakeAgentBackendClient backend = new FakeAgentBackendClient();
        Reconciler reconciler = reconciler(backend, new FakeContainerRuntime());

        reconciler.tick();
        reconciler.tick();
        reconciler.tick();
        assertEquals(1, backend.discoverCalls);

        reconciler.serversChanged();
        reconciler.tick();
        assertEquals(2, backend.discoverCalls);
    }

    @Test
    void anUnchangedStateIsNotReportedEveryTick() {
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
        Reconciler reconciler = reconciler(backend, docker);

        reconciler.tick();
        reconciler.tick();
        reconciler.tick();

        assertEquals(1, backend.reportCalls);
    }
}
