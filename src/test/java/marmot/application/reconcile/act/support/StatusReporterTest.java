package marmot.application.reconcile.act.support;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import marmot.application.reconcile.state.ServerStates;
import marmot.domain.server.DesiredServer;
import marmot.domain.status.ReportedStats;
import marmot.domain.status.RunState;
import marmot.fake.FakeAgentBackendClient;
import marmot.testdata.DesiredServers;

class StatusReporterTest {
    private final FakeAgentBackendClient backend = new FakeAgentBackendClient();
    private final DesiredServer server = DesiredServers.aServer().id("srv1").build();

    private StatusReporter reporter(Duration repeatEvery) {
        return new StatusReporter(backend, new ServerStates(), repeatEvery, e -> false);
    }

    @Test
    void theSameReportIsSentOnlyOnceWithinTheWindow() {
        StatusReporter reporter = reporter(Duration.ofMinutes(1));

        reporter.report(server, RunState.FAILED, "boom");
        reporter.report(server, RunState.FAILED, "boom");

        assertThat(backend.reportCalls).isEqualTo(1);
    }

    @Test
    void reportsWithStatsAreAlwaysSent() {
        StatusReporter reporter = reporter(Duration.ofMinutes(1));
        ReportedStats stats = new ReportedStats(1.0, 100, 200, 0, 0);

        reporter.report(server, RunState.RUNNING, null, stats);
        reporter.report(server, RunState.RUNNING, null, stats);

        assertThat(backend.reportCalls).isEqualTo(2);
    }

    @Test
    void aChangedStateIsSentRightAway() {
        StatusReporter reporter = reporter(Duration.ofMinutes(1));

        reporter.report(server, RunState.STOPPED);
        reporter.report(server, RunState.RUNNING);

        assertThat(backend.reportCalls).isEqualTo(2);
    }
}
