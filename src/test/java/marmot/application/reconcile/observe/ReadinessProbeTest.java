package marmot.application.reconcile.observe;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import marmot.application.reconcile.state.ServerStates;
import marmot.domain.server.DesiredServer;
import marmot.testdata.DesiredServers;

class ReadinessProbeTest {
    private final AtomicBoolean open = new AtomicBoolean(false);
    private final AtomicInteger checks = new AtomicInteger();
    private final ReadinessProbe probe = new ReadinessProbe(
            port -> {
                checks.incrementAndGet();
                return open.get();
            },
            new ServerStates());
    private final DesiredServer server =
            DesiredServers.aServer().containerName("server-1").build();

    @Test
    void aClosedPortHasNotAnswered() {
        assertThat(probe.answered(server)).isFalse();
    }

    @Test
    void onceAnsweredThePortIsNotCheckedAgain() {
        open.set(true);
        assertThat(probe.answered(server)).isTrue();
        open.set(false);

        assertThat(probe.answered(server)).isTrue();
        assertThat(checks.get()).isEqualTo(1);
    }
}
