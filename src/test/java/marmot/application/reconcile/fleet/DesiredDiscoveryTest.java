package marmot.application.reconcile.fleet;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import marmot.fake.FakeAgentBackendClient;
import marmot.testdata.DesiredServers;

class DesiredDiscoveryTest {
    private final FakeAgentBackendClient backend = new FakeAgentBackendClient();

    @Test
    void asksTheBackendOnlyWhenDueOrMarkedStale() {
        backend.desiredServers.add(DesiredServers.aServer().build());
        DesiredDiscovery discovery = new DesiredDiscovery(backend, "node-1", Duration.ofHours(1), e -> true);

        assertThat(discovery.desired())
                .hasValueSatisfying(servers -> assertThat(servers).hasSize(1));
        backend.desiredServers = new java.util.ArrayList<>();
        assertThat(discovery.desired())
                .hasValueSatisfying(servers -> assertThat(servers).hasSize(1));

        discovery.markStale();

        assertThat(discovery.desired()).hasValue(List.of());
    }
}
