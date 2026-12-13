package marmot.concurrency;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.LongSupplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class KeyedLanes {
    static final Duration STUCK_AFTER = Duration.ofMinutes(15);

    static final Duration SKIP_LOG_EVERY = Duration.ofMinutes(1);

    private static final Logger LOGGER = LoggerFactory.getLogger(KeyedLanes.class);

    private final Executor executor;
    private final LongSupplier clock;
    private final Map<String, Lane> busy = new ConcurrentHashMap<>();
    private final AtomicLong skipped = new AtomicLong();

    private KeyedLanes(Executor executor, LongSupplier clock) {
        this.executor = executor;
        this.clock = clock;
    }

    public static KeyedLanes inline() {
        return new KeyedLanes(Runnable::run, System::nanoTime);
    }

    public static KeyedLanes parallel() {
        return parallel(System::nanoTime);
    }

    static KeyedLanes parallel(LongSupplier clock) {
        return new KeyedLanes(
                Executors.newCachedThreadPool(
                        Thread.ofPlatform().daemon().name("marmot-server-", 0).factory()),
                clock);
    }

    public boolean submit(String key, Runnable work) {
        long now = clock.getAsLong();
        warnAboutStuckWork(now);
        Lane current = busy.get(key);
        if (current != null) {
            skip(key, current, now);
            return false;
        }
        return start(key, work, now) == Start.STARTED;
    }

    public void request(String key, Runnable work) {
        while (true) {
            Lane current = busy.get(key);
            if (current != null && current.offer(work)) {
                return;
            }
            if (current == null && start(key, work, clock.getAsLong()) != Start.TAKEN) {
                return;
            }
            Thread.onSpinWait();
        }
    }

    private enum Start {
        STARTED,
        TAKEN,
        REJECTED
    }

    private Start start(String key, Runnable work, long now) {
        Lane mine = new Lane(now);
        if (busy.putIfAbsent(key, mine) != null) {
            return Start.TAKEN;
        }
        try {
            executor.execute(() -> runAll(key, mine, work));
            return Start.STARTED;
        } catch (RejectedExecutionException e) {
            busy.remove(key, mine);
            LOGGER.warn("could not schedule work on {}", key, e);
            return Start.REJECTED;
        }
    }

    private void runAll(String key, Lane lane, Runnable first) {
        Runnable next = first;
        try {
            while (next != null) {
                try {
                    next.run();
                } catch (RuntimeException e) {
                    LOGGER.warn("work on {} failed", key, e);
                }
                next = lane.takeOrClose();
            }
        } finally {
            lane.close();
            busy.remove(key, lane);
        }
    }

    boolean isBusy(String key) {
        return busy.containsKey(key);
    }

    public int busyCount() {
        return busy.size();
    }

    public int stuckCount() {
        long now = clock.getAsLong();
        return (int) busy.values().stream().filter(lane -> lane.stuck(now)).count();
    }

    public long skippedCount() {
        return skipped.get();
    }

    private void skip(String key, Lane current, long now) {
        skipped.incrementAndGet();
        long count = current.skipOnce();
        if (current.dueForSkipLog(now)) {
            LOGGER.info(
                    "skipping work on {} - it has been busy for {}s, {} times skipped so far",
                    key,
                    current.busyFor(now).toSeconds(),
                    count);
        } else {
            LOGGER.debug("skipping work on {} - it is still busy", key);
        }
    }

    private void warnAboutStuckWork(long now) {
        busy.forEach((key, lane) -> {
            if (lane.stuck(now) && lane.firstStuckWarning()) {
                LOGGER.warn(
                        "work on {} has been running for {} minutes - it may be stuck, and the server gets "
                                + "no other work until it ends",
                        key,
                        lane.busyFor(now).toMinutes());
            }
        });
    }
}
