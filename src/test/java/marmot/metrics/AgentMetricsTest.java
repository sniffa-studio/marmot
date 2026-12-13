package marmot.metrics;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AgentMetricsTest {

    @Test
    void ticksAndRoundsAreMeasured(@TempDir Path folder) throws Exception {
        AgentMetrics metrics = new AgentMetrics(folder.resolve("marmot.prom"));
        metrics.timed(() -> {}).run();
        assertThrows(
                IllegalStateException.class,
                () -> metrics.timed(() -> {
                            throw new IllegalStateException("boom");
                        })
                        .run());
        metrics.prepared(Duration.ofSeconds(3));
        metrics.gauge("marmot.servers.running", "Servers this agent runs", () -> 4);
        metrics.counter("marmot.workers.skipped", "Work skipped", () -> 7L);

        metrics.write();

        String written = Files.readString(folder.resolve("marmot.prom"));
        assertTrue(
                written.contains("marmot_reconcile_duration_seconds_count{application=\"marmot\"} 2"));
        assertTrue(written.contains("marmot_reconcile_failures_total{application=\"marmot\"} 1.0"));
        assertTrue(written.contains(
                "marmot_round_prepare_duration_seconds_count{application=\"marmot\"} 1"));
        assertTrue(written.contains("marmot_servers_running{application=\"marmot\"} 4.0"));
        assertTrue(written.contains("marmot_workers_skipped_total{application=\"marmot\"} 7.0"));
        assertFalse(Files.exists(folder.resolve("marmot.prom.tmp")));
    }

    @Test
    void nothingClashesWithTheMetricsOfNodeExporterItself(@TempDir Path folder) {
        String scraped = new AgentMetrics(folder.resolve("marmot.prom")).scrape();

        assertTrue(scraped.contains("marmot_process_start_time_seconds"), scraped);
        assertTrue(scraped.contains("marmot_jvm_memory_used_bytes"), scraped);
        for (String line : scraped.lines().toList()) {
            String name = line.startsWith("# ") ? line.split(" ")[2] : line.split("[{ ]")[0];
            assertTrue(name.startsWith("marmot_"), "not a marmot metric: " + line);
        }
    }

    @Test
    void aMissingFolderIsNotAnError(@TempDir Path folder) {
        new AgentMetrics(folder.resolve("missing/marmot.prom")).write();
        assertFalse(Files.exists(folder.resolve("missing")));
    }
}
