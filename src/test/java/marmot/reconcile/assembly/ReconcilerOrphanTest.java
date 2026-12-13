package marmot.reconcile.assembly;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import marmot.adapter.status.JsonStatusRepository;
import marmot.domain.server.DesiredServer;
import marmot.fake.FakeAgentBackendClient;
import marmot.fake.FakeContainerRuntime;
import marmot.files.TestDirectories;
import marmot.testdata.DesiredServers;

class ReconcilerOrphanTest {
    private static final String NODE_ID = "node-1";

    @TempDir
    Path root;

    private final FakeContainerRuntime docker = new FakeContainerRuntime();
    private final FakeAgentBackendClient backend = new FakeAgentBackendClient();

    private final DesiredServer server = DesiredServers.aServer()
            .id("srv1")
            .clientProjectId("proj1")
            .image("example/proj1:latest")
            .desiredState(DesiredServer.DesiredState.RUNNING)
            .port(25566)
            .containerName("mc-proj1")
            .build();

    private Reconciler reconciler(JsonStatusRepository statusStore) {
        return Reconciler.builder(backend, docker, statusStore, NODE_ID, TestDirectories.under(root))
                .readiness(port -> true)
                .build();
    }

    private void container(String name, String label) {
        docker.existing.add(name);
        docker.running.add(name);
        if (label != null) {
            docker.specLabels.put(name, label);
        }
    }

    @Test
    void aLabelledContainerOutsideTheDesiredListIsStoppedAndRemoved() {
        backend.desiredServers.add(server);
        container("mc-proj1", null);
        container("deleted-round-1", "fp");
        container("somebody-elses-db", null);

        reconciler(new JsonStatusRepository()).tick();

        assertFalse(docker.existing.contains("deleted-round-1"));
        assertFalse(docker.running.contains("deleted-round-1"));
        assertTrue(docker.running.contains("mc-proj1"));
        assertTrue(docker.running.contains("somebody-elses-db"));
    }

    @Test
    void deletingTheLastServerRemovesItsContainerToo() {
        container("deleted-round-1", "fp");

        reconciler(new JsonStatusRepository()).tick();

        assertFalse(docker.existing.contains("deleted-round-1"));
        assertFalse(docker.running.contains("deleted-round-1"));
    }

    @Test
    void aFailedContainerListingRemovesNothing() {
        backend.desiredServers.add(server);
        container("deleted-round-1", "fp");
        docker.failSpecContainers = true;

        reconciler(new JsonStatusRepository()).tick();

        assertTrue(docker.running.contains("deleted-round-1"));
    }
}
