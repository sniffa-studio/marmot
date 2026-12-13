package marmot.common.scheduling;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

public final class NamedPeriodicTask implements AutoCloseable {

    private final String name;
    private final ScheduledExecutorService executor;
    private final AtomicReference<Instant> lastSuccess = new AtomicReference<>();

    private NamedPeriodicTask(String name, ScheduledExecutorService executor) {
        this.name = name;
        this.executor = executor;
    }

    public static NamedPeriodicTask start(String name, Duration interval, Runnable task, Consumer<Throwable> onError) {
        ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread thread = new Thread(r, name);
            thread.setDaemon(true);
            return thread;
        });
        NamedPeriodicTask periodic = new NamedPeriodicTask(name, executor);
        ScheduledFuture<?> _ = executor.scheduleWithFixedDelay(
                () -> periodic.runOnce(task, onError), 0, interval.toMillis(), TimeUnit.MILLISECONDS);
        return periodic;
    }

    private void runOnce(Runnable task, Consumer<Throwable> onError) {
        try {
            task.run();
            lastSuccess.set(Instant.now());
        } catch (Throwable failure) {
            report(failure, onError);
            if (failure instanceof VirtualMachineError fatal) {
                throw fatal;
            }
        }
    }

    private void report(Throwable failure, Consumer<Throwable> onError) {
        try {
            onError.accept(failure);
        } catch (Throwable ignored) {
            System.err.println("Periodic task " + name + " failed: " + failure);
        }
    }

    public Optional<Instant> lastSuccess() {
        return Optional.ofNullable(lastSuccess.get());
    }

    public String name() {
        return name;
    }

    @Override
    public void close() {
        executor.shutdown();
        try {
            if (!executor.awaitTermination(5, TimeUnit.SECONDS)) {
                executor.shutdownNow();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            executor.shutdownNow();
        }
    }
}
