package marmot.reconcile.assembly;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import marmot.adapter.status.JsonStatusRepository;
import marmot.application.port.in.ReconcileResult;
import marmot.domain.container.ContainerSpec;
import marmot.domain.server.DesiredServer;
import marmot.domain.status.RunState;
import marmot.fake.FakeAgentBackendClient;
import marmot.fake.FakeContainerRuntime;
import marmot.files.TestDirectories;
import marmot.testdata.DesiredServers;

class BehaviourContractTest {
    private static final String NODE_ID = "node-1";

    @TempDir
    Path root;

    @Test
    void aServerThatNeverAcceptsConnectionsIsFailedOnTheTenthLook() throws Exception {
        FakeContainerRuntime docker = new FakeContainerRuntime();
        docker.running.add("mc-proj1");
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

        for (int look = 1; look <= 9; look++) {
            assertThat(reconciler.reconcileOne(server)).as("look %d", look).isEqualTo(ReconcileResult.STARTING);
        }
        assertThat(reconciler.reconcileOne(server)).isEqualTo(ReconcileResult.FAILED);
        assertThat(backend.reportedStates).containsEntry("srv1", RunState.FAILED);
        assertThat(docker.running)
                .as("a slow server is reported, not torn down")
                .contains("mc-proj1");
    }

    @Test
    void thePaperJarAndTheAotCacheAreNotPartOfTheFingerprint() {
        assertThat(spec("", "").fingerprint())
                .isEqualTo(spec("paper-26.2-41.jar", "paper-26.2-41.aot").fingerprint());
    }

    @Test
    void anyShapeChangeIsPartOfTheFingerprint() {
        ContainerSpec base = spec("", "");
        ContainerSpec otherPort = new ContainerSpec(
                base.name(),
                base.image(),
                25570,
                base.containerPort(),
                base.rconPort(),
                base.rconPassword(),
                base.serverType(),
                base.version(),
                base.proxy(),
                base.dataDir(),
                base.memoryMb(),
                base.extraEnv(),
                base.template(),
                "",
                "",
                base.exposed());

        assertThat(otherPort.fingerprint()).isNotEqualTo(base.fingerprint());
    }

    private static ContainerSpec spec(String paperJar, String paperAot) {
        return new ContainerSpec(
                "race-1",
                "itzg/minecraft-server:2026.10.0-java25",
                25566,
                25565,
                25575,
                "secret",
                "PAPER",
                "26.2",
                false,
                "/var/lib/marmot/run/race-1",
                2048,
                Map.of("DIFFICULTY", "easy"),
                "race",
                paperJar,
                paperAot,
                false);
    }
}
