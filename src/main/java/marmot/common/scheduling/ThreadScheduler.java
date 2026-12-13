package marmot.common.scheduling;

import java.time.Clock;
import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

public final class ThreadScheduler implements Scheduler {

    private final String name;
    private final ScheduledThreadPoolExecutor executor;
    private final Consumer<Throwable> onError;
    private final Duration shutdownWait;

    private ThreadScheduler(Builder builder) {
        this.name = builder.name;
        this.onError = builder.onError != null ? builder.onError : this::log;
        this.shutdownWait = builder.shutdownWait;
        this.executor = new ScheduledThreadPoolExecutor(builder.threads, threads(builder.name, builder.threads));
        this.executor.setRemoveOnCancelPolicy(true);
        this.executor.setExecuteExistingDelayedTasksAfterShutdownPolicy(false);
        this.executor.setContinueExistingPeriodicTasksAfterShutdownPolicy(false);
    }

    static Builder builder(String name) {
        return new Builder(name);
    }

    public String name() {
        return name;
    }

    @Override
    public Clock clock() {
        return Clock.systemUTC();
    }

    @Override
    public void execute(Runnable task) {
        executor.execute(guarded(task));
    }

    @Override
    public Task after(Duration delay, Runnable task) {
        return handle(executor.schedule(guarded(task), millis(delay), TimeUnit.MILLISECONDS));
    }

    @Override
    public Task every(Duration period, Duration firstAfter, Runnable task) {
        if (period.isZero() || period.isNegative()) {
            throw new IllegalArgumentException("period must be positive");
        }
        return handle(executor.scheduleWithFixedDelay(guarded(task), millis(firstAfter), period.toMillis(),
                TimeUnit.MILLISECONDS));
    }

    public boolean isClosed() {
        return executor.isShutdown();
    }

    @Override
    public void close() {
        executor.shutdown();
        try {
            if (!executor.awaitTermination(shutdownWait.toMillis(), TimeUnit.MILLISECONDS)) {
                executor.shutdownNow();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            executor.shutdownNow();
        }
    }

    private Runnable guarded(Runnable task) {
        Objects.requireNonNull(task, "task");
        return () -> {
            try {
                task.run();
            } catch (Throwable failure) {
                if (failure instanceof VirtualMachineError fatal) {
                    throw fatal;
                }
                try {
                    onError.accept(failure);
                } catch (RuntimeException ignored) {
                    log(failure);
                }
            }
        };
    }

    private void log(Throwable failure) {
        System.getLogger(ThreadScheduler.class.getName())
                .log(System.Logger.Level.WARNING, "task in scheduler " + name + " failed", failure);
    }

    private static long millis(Duration delay) {
        return Math.max(0, delay.toMillis());
    }

    private static Task handle(ScheduledFuture<?> future) {
        return new Task() {
            @Override
            public void cancel() {
                future.cancel(false);
            }

            @Override
            public boolean cancelled() {
                return future.isCancelled();
            }
        };
    }

    private static ThreadFactory threads(String name, int count) {
        AtomicInteger number = new AtomicInteger();
        return runnable -> {
            Thread thread = new Thread(runnable, count == 1 ? name : name + "-" + number.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        };
    }

    public static final class Builder {

        private final String name;
        private int threads = 1;
        private Consumer<Throwable> onError;
        private Duration shutdownWait = Duration.ofSeconds(5);

        private Builder(String name) {
            if (name == null || name.isBlank()) {
                throw new IllegalArgumentException("name must not be blank");
            }
            this.name = name;
        }

        public Builder threads(int threads) {
            if (threads < 1) {
                throw new IllegalArgumentException("threads must be at least 1");
            }
            this.threads = threads;
            return this;
        }

        public Builder onError(Consumer<Throwable> onError) {
            this.onError = Objects.requireNonNull(onError, "onError");
            return this;
        }

        public Builder shutdownWait(Duration shutdownWait) {
            this.shutdownWait = Objects.requireNonNull(shutdownWait, "shutdownWait");
            return this;
        }

        public ThreadScheduler build() {
            return new ThreadScheduler(this);
        }
    }
}
