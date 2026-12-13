package marmot.backend;

import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import marmot.common.resilience.Backoff;
import marmot.common.resilience.Reconnect;
import marmot.common.scheduling.Scheduler;

public final class ReconnectingStream {
    private static final Logger LOGGER = LoggerFactory.getLogger(ReconnectingStream.class);

    static final Backoff BACKOFF =
            Backoff.exponential(Duration.ofSeconds(2), Duration.ofSeconds(30)).withJitter(0.5);

    static final Duration STABLE = Duration.ofMinutes(1);

    private final Reconnect reconnect;

    public ReconnectingStream(String name, Runnable open) {
        this(name, open, () -> {});
    }

    public ReconnectingStream(String name, Runnable open, Runnable resync) {
        this(name, open, resync, Scheduler.named("marmot-" + name.replace(' ', '-')));
    }

    ReconnectingStream(String name, Runnable open, Runnable resync, Scheduler scheduler) {
        this.reconnect = Reconnect.builder(name, open)
                .backoff(BACKOFF)
                .stableAfter(STABLE)
                .scheduler(scheduler)
                .afterReopen(() -> resync(name, resync))
                .onClosed((error, wait) -> log(name, error, wait))
                .build();
    }

    public void start() {
        reconnect.start();
    }

    public void delivered() {
        reconnect.delivered();
    }

    public void closed(Throwable error) {
        reconnect.closed(error);
    }

    private static void resync(String name, Runnable resync) {
        try {
            resync.run();
        } catch (RuntimeException e) {
            LOGGER.warn("{} resync after reopening failed", name, e);
        }
    }

    private static void log(String name, Throwable error, Duration wait) {
        if (error == null) {
            LOGGER.info("{} closed, reopening in {}ms", name, wait.toMillis());
        } else {
            LOGGER.warn("{} failed ({}), reopening in {}ms", name, error.getMessage(), wait.toMillis());
        }
    }
}
