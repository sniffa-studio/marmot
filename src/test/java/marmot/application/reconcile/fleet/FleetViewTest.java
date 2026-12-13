package marmot.application.reconcile.fleet;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import marmot.domain.container.ContainerSnapshot;
import marmot.domain.server.DesiredServer;
import marmot.testdata.DesiredServers;

class FleetViewTest {
    private final DesiredServer live =
            DesiredServers.aServer().id("a").containerName("a-1").build();
    private final DesiredServer frozen =
            DesiredServers.aServer().id("b").containerName("b-1").build();
    private final DesiredServer gone =
            DesiredServers.aServer().id("c").containerName("c-1").build();

    @Test
    void onlyUnpausedRunningContainersCountAsRunning() {
        FleetView view = new FleetView();

        view.update(
                List.of(live, frozen, gone),
                Map.of(
                        "a-1", new ContainerSnapshot(true, true, 0, "spec"),
                        "b-1", new ContainerSnapshot(true, true, 0, "spec", 0, true)));

        assertThat(view.known()).containsExactly(live, frozen, gone);
        assertThat(view.running()).containsExactly(live);
        assertThat(view.snapshot(gone)).isEqualTo(ContainerSnapshot.MISSING);
        assertThat(view.byContainer("b-1")).contains(frozen);
        assertThat(view.byContainer("x-1")).isEmpty();
    }
}
