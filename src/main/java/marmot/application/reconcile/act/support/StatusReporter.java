package marmot.application.reconcile.act.support;

import java.io.IOException;
import java.time.Duration;
import java.util.function.Predicate;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import marmot.application.port.backend.StatusPublisher;
import marmot.application.reconcile.state.LastReport;
import marmot.application.reconcile.state.ServerStates;
import marmot.domain.server.DesiredServer;
import marmot.domain.status.ReportedStats;
import marmot.domain.status.RunState;

public final class StatusReporter {
    private static final Logger LOGGER = LoggerFactory.getLogger(StatusReporter.class);

    private final StatusPublisher publisher;
    private final ServerStates states;
    private final Duration repeatEvery;
    private final Predicate<IOException> absorbed;

    public StatusReporter(
            StatusPublisher publisher, ServerStates states, Duration repeatEvery, Predicate<IOException> absorbed) {
        this.publisher = publisher;
        this.states = states;
        this.repeatEvery = repeatEvery;
        this.absorbed = absorbed;
    }

    public void report(DesiredServer server, RunState state) {
        report(server, state, null, null);
    }

    public void report(DesiredServer server, RunState state, @Nullable String detail) {
        report(server, state, detail, null);
    }

    public void report(DesiredServer server, RunState state, @Nullable String detail, @Nullable ReportedStats stats) {
        long now = System.nanoTime();
        LastReport last = states.of(server.containerName()).lastReport();
        if (stats == null && last != null && last.repeatedBy(state, detail, now, repeatEvery)) {
            return;
        }
        try {
            publisher.reportStatus(server.id(), state, detail, stats);
            states.update(
                    server.containerName(), current -> current.withLastReport(new LastReport(state, detail, now)));
        } catch (IOException e) {
            if (!absorbed.test(e)) {
                LOGGER.warn("reportStatus failed for server {}", server.id(), e);
            }
        }
    }
}
