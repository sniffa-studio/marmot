package marmot.concurrency;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import org.jspecify.annotations.Nullable;

final class Lane {
    private final long since;
    private final AtomicLong loggedAt;
    private final AtomicLong skipped = new AtomicLong();
    private final AtomicBoolean warned = new AtomicBoolean();
    private @Nullable Runnable pending;
    private boolean closed;

    Lane(long since) {
        this.since = since;
        this.loggedAt = new AtomicLong(since - KeyedLanes.SKIP_LOG_EVERY.toNanos());
    }

    boolean stuck(long now) {
        return now - since >= KeyedLanes.STUCK_AFTER.toNanos();
    }

    Duration busyFor(long now) {
        return Duration.ofNanos(now - since);
    }

    long skipOnce() {
        return skipped.incrementAndGet();
    }

    boolean dueForSkipLog(long now) {
        long logged = loggedAt.get();
        return now - logged >= KeyedLanes.SKIP_LOG_EVERY.toNanos() && loggedAt.compareAndSet(logged, now);
    }

    boolean firstStuckWarning() {
        return warned.compareAndSet(false, true);
    }

    synchronized boolean offer(Runnable work) {
        if (closed) {
            return false;
        }
        pending = work;
        return true;
    }

    synchronized @Nullable Runnable takeOrClose() {
        Runnable next = pending;
        pending = null;
        if (next == null) {
            closed = true;
        }
        return next;
    }

    synchronized void close() {
        pending = null;
        closed = true;
    }
}
