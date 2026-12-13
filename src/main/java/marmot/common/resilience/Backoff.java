package marmot.common.resilience;

import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.DoubleSupplier;

public record Backoff(Duration first, Duration max, double multiplier, double jitter) {

    public Backoff {
        Objects.requireNonNull(first, "first");
        Objects.requireNonNull(max, "max");
        if (first.isNegative() || max.isNegative()) {
            throw new IllegalArgumentException("delays must not be negative");
        }
        if (max.compareTo(first) < 0) {
            throw new IllegalArgumentException("max must not be shorter than first");
        }
        if (multiplier < 1.0) {
            throw new IllegalArgumentException("multiplier must be at least 1.0");
        }
        if (jitter < 0.0 || jitter > 1.0) {
            throw new IllegalArgumentException("jitter must be between 0 and 1");
        }
    }

    public static Backoff fixed(Duration delay) {
        return new Backoff(delay, delay, 1.0, 0.0);
    }

    public static Backoff exponential(Duration first, Duration max) {
        return new Backoff(first, max, 2.0, 0.0);
    }

    public Backoff withMultiplier(double multiplier) {
        return new Backoff(first, max, multiplier, jitter);
    }

    public Backoff withJitter(double jitter) {
        return new Backoff(first, max, multiplier, jitter);
    }

    public Duration delay(int retry) {
        if (retry < 0) {
            throw new IllegalArgumentException("retry must not be negative");
        }
        double millis = first.toMillis() * Math.pow(multiplier, retry);
        return Duration.ofMillis((long) Math.min(millis, (double) max.toMillis()));
    }

    public Duration delay(int retry, double random) {
        if (random < 0.0 || random > 1.0) {
            throw new IllegalArgumentException("random must be between 0 and 1");
        }
        long base = delay(retry).toMillis();
        double factor = 1.0 - jitter + 2.0 * jitter * random;
        return Duration.ofMillis(Math.round(base * factor));
    }

    public Waits waits() {
        return new Waits(this, () -> ThreadLocalRandom.current().nextDouble());
    }

    public Waits waits(DoubleSupplier random) {
        return new Waits(this, random);
    }

    public static final class Waits {

        private final Backoff backoff;
        private final DoubleSupplier random;
        private int failures;

        private Waits(Backoff backoff, DoubleSupplier random) {
            this.backoff = backoff;
            this.random = random;
        }

        public synchronized Duration next() {
            Duration wait = backoff.delay(failures, random.getAsDouble());
            if (failures < Integer.MAX_VALUE) {
                failures++;
            }
            return wait;
        }

        public synchronized void reset() {
            failures = 0;
        }

        public synchronized int failures() {
            return failures;
        }
    }
}
