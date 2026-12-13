package marmot.reconcile.assembly;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import marmot.adapter.status.JsonStatusRepository;
import marmot.application.port.in.ReconcileResult;
import marmot.domain.server.DesiredServer;
import marmot.domain.status.RunState;
import marmot.domain.status.ServerStatus;
import marmot.fake.FakeAgentBackendClient;
import marmot.fake.FakeContainerRuntime;
import marmot.files.TestDirectories;
import marmot.testdata.DesiredServers;

class ReconcilerRecoveryTest {
    private static final String NODE_ID = "node-1";

    @TempDir
    Path root;

    private final FakeContainerRuntime docker = new FakeContainerRuntime();
    private final FakeAgentBackendClient backend = new FakeAgentBackendClient();
    private final MutableClock clock = new MutableClock();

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
                .clock(clock)
                .build();
    }

    @Test
    void aFailedServerIsRetriedAfterFifteenMinutesWhileStillReportedFailed() throws Exception {
        JsonStatusRepository statusStore = new JsonStatusRepository();
        statusStore.update("srv1", new ServerStatus(RunState.FAILED, 5, "logs"));
        Reconciler reconciler = reconciler(statusStore);

        assertEquals(ReconcileResult.MAX_ATTEMPTS_REACHED, reconciler.reconcileOne(server));
        clock.advance(Duration.ofMinutes(14));
        assertEquals(ReconcileResult.MAX_ATTEMPTS_REACHED, reconciler.reconcileOne(server));
        assertEquals(RunState.FAILED, backend.reportedStates.get("srv1"));
        assertTrue(docker.runCalls.isEmpty());

        clock.advance(Duration.ofMinutes(2));
        assertEquals(ReconcileResult.STARTED, reconciler.reconcileOne(server));

        assertEquals(1, statusStore.get("srv1").attempts());
        assertEquals(0, statusStore.get("srv1").failedAtMillis());
    }

    @Test
    void theRetryClockSurvivesAnAgentRestartAndLegacyStateFiles() throws Exception {
        Path file = root.resolve("status.json");
        Files.writeString(
                file, "{\"srv1\":{\"state\":\"FAILED\",\"attempts\":5,\"lastLogs\":null,\"startupTicks\":0}}");

        Reconciler first = reconciler(new JsonStatusRepository(file));
        assertEquals(ReconcileResult.MAX_ATTEMPTS_REACHED, first.reconcileOne(server));

        clock.advance(Duration.ofMinutes(16));
        Reconciler afterRestart = reconciler(new JsonStatusRepository(file));

        assertEquals(ReconcileResult.STARTED, afterRestart.reconcileOne(server));
    }

    private static final class MutableClock extends Clock {
        private Instant now = Instant.parse("2026-11-12T12:00:00Z");

        void advance(Duration duration) {
            now = now.plus(duration);
        }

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
            return now;
        }
    }
}
