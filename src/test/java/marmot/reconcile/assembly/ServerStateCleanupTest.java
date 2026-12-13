package marmot.reconcile.assembly;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import marmot.adapter.status.JsonStatusRepository;
import marmot.application.reconcile.state.ServerState;
import marmot.domain.server.DesiredServer;
import marmot.fake.FakeAgentBackendClient;
import marmot.fake.FakeContainerRuntime;
import marmot.files.TestDirectories;
import marmot.testdata.DesiredServers;

class ServerStateCleanupTest {
    @TempDir
    Path root;

    private final FakeContainerRuntime docker = new FakeContainerRuntime();
    private final FakeAgentBackendClient backend = new FakeAgentBackendClient();

    private final DesiredServer first = running("srv1", "mc-proj1", 25566);
    private final DesiredServer second = running("srv2", "mc-proj2", 25567);

    private DesiredServer running(String id, String containerName, int port) {
        docker.existing.add(containerName);
        docker.running.add(containerName);
        return DesiredServers.aServer()
                .id(id)
                .containerName(containerName)
                .port(port)
                .build();
    }

    private Reconciler reconciler() {
        return Reconciler.builder(backend, docker, new JsonStatusRepository(), "node-1", TestDirectories.under(root))
                .readiness(port -> true)
                .build();
    }

    @Test
    void forgetsTheStateOfAServerThatDisappeared() {
        Reconciler reconciler = reconciler();
        backend.desiredServers = new ArrayList<>(List.of(first, second));
        reconciler.tick();
        assertThat(reconciler.states().of("mc-proj1").answered()).isTrue();

        backend.desiredServers = new ArrayList<>(List.of(second));
        reconciler.tick();

        assertThat(reconciler.states().of("mc-proj1")).isEqualTo(ServerState.INITIAL);
        assertThat(reconciler.states().of("mc-proj2").answered()).isTrue();
        assertThat(reconciler.states().size()).isEqualTo(1);
    }

    @Test
    void anEmptyDesiredListKeepsEveryState() {
        Reconciler reconciler = reconciler();
        backend.desiredServers = new ArrayList<>(List.of(first, second));
        reconciler.tick();

        backend.desiredServers = new ArrayList<>();
        reconciler.tick();

        assertThat(reconciler.states().size()).isEqualTo(2);
    }
}
