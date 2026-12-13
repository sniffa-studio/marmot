package marmot.metrics;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.FunctionCounter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.Meter;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.binder.jvm.JvmGcMetrics;
import io.micrometer.core.instrument.binder.jvm.JvmMemoryMetrics;
import io.micrometer.core.instrument.binder.jvm.JvmThreadMetrics;
import io.micrometer.core.instrument.binder.system.UptimeMetrics;
import io.micrometer.core.instrument.config.MeterFilter;
import io.micrometer.prometheusmetrics.PrometheusConfig;
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class AgentMetrics {

    public static final Path DEFAULT_FILE = Path.of("/var/lib/node_exporter/textfile/marmot.prom");

    private static final Logger LOGGER = LoggerFactory.getLogger(AgentMetrics.class);

    static final String PREFIX = "marmot.";

    static final String OWN_PREFIX = "marmot.";

    private static final Duration[] BUCKETS = {
        Duration.ofMillis(100), Duration.ofMillis(250), Duration.ofMillis(500), Duration.ofSeconds(1),
        Duration.ofSeconds(2), Duration.ofSeconds(5), Duration.ofSeconds(10), Duration.ofSeconds(30),
        Duration.ofSeconds(60)
    };

    private final PrometheusMeterRegistry registry = new PrometheusMeterRegistry(PrometheusConfig.DEFAULT);
    private final Path file;
    private final Timer reconcile;
    private final Timer prepare;
    private final Counter failedTicks;
    private boolean warned;

    public AgentMetrics(Path file) {
        this.file = file;
        registry.config().commonTags("application", "marmot");
        registry.config().meterFilter(new MeterFilter() {
            @Override
            public Meter.Id map(Meter.Id id) {
                return id.getName().startsWith(PREFIX) ? id : id.withName(OWN_PREFIX + id.getName());
            }
        });
        new JvmMemoryMetrics().bindTo(registry);
        new JvmGcMetrics().bindTo(registry);
        new JvmThreadMetrics().bindTo(registry);
        new UptimeMetrics().bindTo(registry);
        reconcile = Timer.builder("marmot.reconcile.duration")
                .description("How long one reconcile tick took")
                .serviceLevelObjectives(BUCKETS)
                .register(registry);
        prepare = Timer.builder("marmot.round.prepare.duration")
                .description("How long copying the files of a new round took")
                .serviceLevelObjectives(BUCKETS)
                .register(registry);
        failedTicks = Counter.builder("marmot.reconcile.failures")
                .description("Reconcile ticks that ended in an error")
                .register(registry);
    }

    public Runnable timed(Runnable tick) {
        return () -> {
            Timer.Sample sample = Timer.start(registry);
            try {
                tick.run();
            } catch (RuntimeException e) {
                failedTicks.increment();
                throw e;
            } finally {
                sample.stop(reconcile);
            }
        };
    }

    public void prepared(Duration took) {
        prepare.record(took);
    }

    public void gauge(String name, String description, Supplier<Number> value) {
        Gauge.builder(name, value).description(description).register(registry);
    }

    public void counter(String name, String description, Supplier<Number> total) {
        FunctionCounter.builder(name, total, value -> value.get().doubleValue())
                .description(description)
                .register(registry);
    }

    public String scrape() {
        return registry.scrape();
    }

    public void write() {
        Path folder = file.getParent();
        if (folder == null || !Files.isDirectory(folder)) {
            if (!warned) {
                LOGGER.info("no textfile folder at {}, agent metrics stay off", folder);
                warned = true;
            }
            return;
        }
        Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
        try {
            Files.writeString(temporary, scrape(), StandardCharsets.UTF_8);
            Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            LOGGER.warn("could not write agent metrics to {}: {}", file, e.getMessage());
        }
    }
}
