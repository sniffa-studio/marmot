package marmot.common.scheduling;

import java.time.Clock;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicBoolean;

public interface Scheduler extends AutoCloseable {

    static Scheduler named(String name) {
        return builder(name).build();
    }

    static ThreadScheduler.Builder builder(String name) {
        return ThreadScheduler.builder(name);
    }

    Clock clock();

    void execute(Runnable task);

    Task after(Duration delay, Runnable task);

    Task every(Duration period, Duration firstAfter, Runnable task);

    default Task every(Duration period, Runnable task) {
        return every(period, period, task);
    }

    default Trigger coalescing(Duration delay, Runnable task) {
        AtomicBoolean queued = new AtomicBoolean();
        return () -> {
            if (queued.compareAndSet(false, true)) {
                Runnable run = () -> {
                    queued.set(false);
                    task.run();
                };
                if (delay.isZero()) {
                    execute(run);
                } else {
                    after(delay, run);
                }
            }
        };
    }

    @Override
    void close();

    interface Task {
        void cancel();

        boolean cancelled();
    }

    @FunctionalInterface
    interface Trigger {
        void fire();
    }
}
