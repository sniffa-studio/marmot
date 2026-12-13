package marmot.common.resilience;

import marmot.common.scheduling.Scheduler;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

public final class Reconnect implements AutoCloseable {

    private final String name;
    private final Runnable open;
    private final Runnable afterReopen;
    private final Listener listener;
    private final Duration stableAfter;
    private final Scheduler scheduler;
    private final boolean ownsScheduler;
    private final Backoff.Waits waits;
    private final AtomicReference<Instant> openedAt = new AtomicReference<>();
    private final AtomicReference<Scheduler.Task> pending = new AtomicReference<>();
    private final AtomicBoolean closed = new AtomicBoolean();

    private Reconnect(Builder builder) {
        this.name = builder.name;
        this.open = builder.open;
        this.afterReopen = builder.afterReopen;
        this.listener = builder.listener;
        this.stableAfter = builder.stableAfter;
        this.ownsScheduler = builder.scheduler == null;
        this.scheduler = ownsScheduler ? Scheduler.named(builder.name) : builder.scheduler;
        this.waits = builder.backoff.waits();
    }

    public static Builder builder(String name, Runnable open) {
        return new Builder(name, open);
    }

    public String name() {
        return name;
    }

    public void start() {
        if (closed.get()) {
            return;
        }
        openedAt.set(scheduler.clock().instant());
        open.run();
    }

    public void delivered() {
        waits.reset();
    }

    public Duration closed(Throwable error) {
        if (closed.get()) {
            return Duration.ZERO;
        }
        Instant since = openedAt.get();
        if (since != null && !scheduler.clock().instant().isBefore(since.plus(stableAfter))) {
            waits.reset();
        }
        Duration wait = waits.next();
        listener.closed(error, wait);
        Scheduler.Task next = scheduler.after(wait, this::reopen);
        Scheduler.Task previous = pending.getAndSet(next);
        if (previous != null) {
            previous.cancel();
        }
        return wait;
    }

    public int failures() {
        return waits.failures();
    }

    public boolean isClosed() {
        return closed.get();
    }

    @Override
    public void close() {
        if (!closed.compareAndSet(false, true)) {
            return;
        }
        Scheduler.Task task = pending.getAndSet(null);
        if (task != null) {
            task.cancel();
        }
        if (ownsScheduler) {
            scheduler.close();
        }
    }

    private void reopen() {
        if (closed.get()) {
            return;
        }
        try {
            start();
        } catch (RuntimeException failure) {
            closed(failure);
            return;
        }
        afterReopen.run();
    }

    @FunctionalInterface
    public interface Listener {
        void closed(Throwable error, Duration wait);
    }

    public static final class Builder {

        private final String name;
        private final Runnable open;
        private Runnable afterReopen = () -> { };
        private Listener listener = (error, wait) -> { };
        private Backoff backoff = Backoff.exponential(Duration.ofSeconds(2), Duration.ofSeconds(30)).withJitter(0.5);
        private Duration stableAfter = Duration.ofMinutes(1);
        private Scheduler scheduler;

        private Builder(String name, Runnable open) {
            this.name = Objects.requireNonNull(name, "name");
            this.open = Objects.requireNonNull(open, "open");
        }

        public Builder afterReopen(Runnable afterReopen) {
            this.afterReopen = Objects.requireNonNull(afterReopen, "afterReopen");
            return this;
        }

        public Builder onClosed(Listener listener) {
            this.listener = Objects.requireNonNull(listener, "listener");
            return this;
        }

        public Builder backoff(Backoff backoff) {
            this.backoff = Objects.requireNonNull(backoff, "backoff");
            return this;
        }

        public Builder stableAfter(Duration stableAfter) {
            this.stableAfter = Objects.requireNonNull(stableAfter, "stableAfter");
            return this;
        }

        public Builder scheduler(Scheduler scheduler) {
            this.scheduler = Objects.requireNonNull(scheduler, "scheduler");
            return this;
        }

        public Reconnect build() {
            return new Reconnect(this);
        }
    }
}
