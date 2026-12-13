package marmot.local;

import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import marmot.domain.server.DesiredServer;
import marmot.domain.status.ReportedStats;
import marmot.domain.status.RunState;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class SleepWatch {
    private static final Logger LOGGER = LoggerFactory.getLogger(SleepWatch.class);

    private final LocalBackend backend;
    private final Clock clock;
    private final Map<String, Instant> emptySince = new ConcurrentHashMap<>();

    public SleepWatch(LocalBackend backend, Clock clock) {
        this.backend = backend;
        this.clock = clock;
    }

    public void tick() {
        Instant now = clock.instant();
        Set<String> seen = new HashSet<>();
        for (ServerView view : backend.servers()) {
            seen.add(view.name());
            check(view, now);
        }
        emptySince.keySet().retainAll(seen);
    }

    private void check(ServerView view, Instant now) {
        Duration after = view.sleepAfter();
        if (after.isZero()
                || view.desired().proxy()
                || view.desired().desiredState() != DesiredServer.DesiredState.RUNNING
                || view.state() != RunState.RUNNING) {
            emptySince.remove(view.name());
            return;
        }
        ReportedStats stats = view.stats();
        if (stats == null || stats.playersMax() <= 0) {
            return;
        }
        if (stats.playersOnline() > 0) {
            emptySince.remove(view.name());
            return;
        }
        Instant since = emptySince.computeIfAbsent(view.name(), name -> now);
        if (Duration.between(since, now).compareTo(after) < 0) {
            return;
        }
        emptySince.remove(view.name());
        try {
            backend.sleep(view.name(), "empty for " + Duration.between(since, now).toSeconds() + "s");
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("could not put {} to sleep, trying again on the next check", view.name(), e);
        }
    }
}
