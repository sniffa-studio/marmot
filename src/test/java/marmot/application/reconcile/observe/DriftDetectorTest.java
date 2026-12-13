package marmot.application.reconcile.observe;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import marmot.application.reconcile.state.ServerStates;
import marmot.domain.container.ContainerSnapshot;
import marmot.domain.server.DesiredServer;
import marmot.testdata.DesiredServers;

class DriftDetectorTest {
    private final ServerStates states = new ServerStates();
    private final DriftDetector detector = new DriftDetector(server -> "current", states);
    private final DesiredServer server =
            DesiredServers.aServer().containerName("server-1").build();

    @Test
    void aContainerWithoutLabelIsNeverDrift() {
        assertThat(detector.drifted(server, new ContainerSnapshot(true, true, 0, null)))
                .isFalse();
        assertThat(detector.drifted(server, new ContainerSnapshot(true, true, 0, " ")))
                .isFalse();
        assertThat(states.of("server-1").unlabelled()).isTrue();
    }

    @Test
    void anOlderFingerprintIsDrift() {
        assertThat(detector.drifted(server, new ContainerSnapshot(true, true, 0, "older")))
                .isTrue();
    }

    @Test
    void theCurrentFingerprintIsNoDriftAndClearsTheUnlabelledMark() {
        detector.drifted(server, new ContainerSnapshot(true, true, 0, null));

        assertThat(detector.drifted(server, new ContainerSnapshot(true, true, 0, "current")))
                .isFalse();
        assertThat(states.of("server-1").unlabelled()).isFalse();
    }
}
