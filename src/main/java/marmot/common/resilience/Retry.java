package marmot.common.resilience;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.Callable;
import java.util.function.Predicate;

public final class Retry {

    private final int attempts;
    private final Backoff backoff;
    private final Predicate<Throwable> retryOn;
    private final Listener listener;
    private final Sleeper sleeper;

    private Retry(Builder builder) {
        this.attempts = builder.attempts;
        this.backoff = builder.backoff;
        this.retryOn = builder.retryOn;
        this.listener = builder.listener;
        this.sleeper = builder.sleeper;
    }

    public static Builder builder() {
        return new Builder();
    }

    public static Retry of(RetryPolicy policy) {
        return following(policy).build();
    }

    public static <T> T execute(RetryPolicy policy, Callable<T> action) throws Exception {
        return execute(policy, e -> true, action);
    }

    public static <T> T execute(RetryPolicy policy, Predicate<Exception> retryable, Callable<T> action) throws Exception {
        return following(policy)
                .retryOn(failure -> failure instanceof Exception e && retryable.test(e))
                .build()
                .call(action::call);
    }

    private static Builder following(RetryPolicy policy) {
        return builder()
                .attempts(policy.maxAttempts())
                .backoff(new Backoff(policy.initialDelay(), policy.maxDelay(), policy.backoffMultiplier(), 0.0));
    }

    public int attempts() {
        return attempts;
    }

    public Backoff backoff() {
        return backoff;
    }

    public <T, E extends Exception> T call(Attempt<T, E> action) throws E, InterruptedException {
        return call(action, Retry::never);
    }

    public <T, E extends Exception> T call(Attempt<T, E> action, Predicate<? super T> retryResult)
            throws E, InterruptedException {
        Objects.requireNonNull(action, "action");
        Objects.requireNonNull(retryResult, "retryResult");
        Backoff.Waits waits = backoff.waits();
        List<Exception> earlier = new ArrayList<>();
        for (int attempt = 1; ; attempt++) {
            T result;
            try {
                result = action.call();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw e;
            } catch (Exception e) {
                if (attempt >= attempts || !retryOn.test(e)) {
                    suppressInto(e, earlier);
                    throw Retry.<E>rethrow(e);
                }
                earlier.add(e);
                pause(attempt, e, waits.next());
                continue;
            }
            if (attempt >= attempts || !retryResult.test(result)) {
                return result;
            }
            pause(attempt, null, waits.next());
        }
    }

    public <E extends Exception> void run(Task<E> action) throws E, InterruptedException {
        call(() -> {
            action.run();
            return null;
        });
    }

    private void pause(int attempt, Exception failure, Duration wait) throws InterruptedException {
        listener.retrying(attempt, failure, wait);
        try {
            sleeper.sleep(wait);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw e;
        }
    }

    @SuppressWarnings("ReferenceEquality")
    private static void suppressInto(Exception failure, List<Exception> earlier) {
        for (Exception previous : earlier) {
            if (previous != failure) {
                failure.addSuppressed(previous);
            }
        }
    }

    private static boolean never(Object result) {
        return false;
    }

    @SuppressWarnings({"unchecked", "TypeParameterUnusedInFormals"})
    private static <E extends Exception> E rethrow(Exception failure) {
        if (failure instanceof RuntimeException runtime) {
            throw runtime;
        }
        return (E) failure;
    }

    @FunctionalInterface
    public interface Attempt<T, E extends Exception> {
        T call() throws E, InterruptedException;
    }

    @FunctionalInterface
    public interface Task<E extends Exception> {
        void run() throws E, InterruptedException;
    }

    @FunctionalInterface
    public interface Listener {
        void retrying(int attempt, Exception failure, Duration wait);
    }

    @FunctionalInterface
    public interface Sleeper {
        Sleeper SYSTEM = duration -> Thread.sleep(duration.toMillis());

        void sleep(Duration duration) throws InterruptedException;
    }

    public static final class Builder {

        private int attempts = 3;
        private Backoff backoff = Backoff.exponential(Duration.ofMillis(200), Duration.ofSeconds(5));
        private Predicate<Throwable> retryOn = failure -> true;
        private Listener listener = (attempt, failure, wait) -> { };
        private Sleeper sleeper = Sleeper.SYSTEM;

        private Builder() {
        }

        public Builder attempts(int attempts) {
            if (attempts < 1) {
                throw new IllegalArgumentException("attempts must be at least 1");
            }
            this.attempts = attempts;
            return this;
        }

        public Builder backoff(Backoff backoff) {
            this.backoff = Objects.requireNonNull(backoff, "backoff");
            return this;
        }

        @SafeVarargs
        public final Builder retryOn(Class<? extends Throwable>... types) {
            this.retryOn = failure -> {
                for (Class<? extends Throwable> type : types) {
                    if (type.isInstance(failure)) {
                        return true;
                    }
                }
                return false;
            };
            return this;
        }

        public Builder retryOn(Predicate<Throwable> retryOn) {
            this.retryOn = Objects.requireNonNull(retryOn, "retryOn");
            return this;
        }

        public Builder onRetry(Listener listener) {
            this.listener = Objects.requireNonNull(listener, "listener");
            return this;
        }

        public Builder sleeper(Sleeper sleeper) {
            this.sleeper = Objects.requireNonNull(sleeper, "sleeper");
            return this;
        }

        public Retry build() {
            return new Retry(this);
        }
    }
}
