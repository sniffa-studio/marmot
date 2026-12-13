package marmot.adapter.docker.json;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import marmot.adapter.docker.run.RunCommand;
import marmot.domain.container.ContainerSnapshot;
import marmot.domain.container.ContainerStats;

class DockerApiJsonTest {
    @Test
    void readsTheStateOfARunningContainer() throws Exception {
        ContainerSnapshot snapshot = DockerApiJson.snapshot("""
                {"Name":"/pillarsoffortune-1","RestartCount":2,
                 "State":{"Running":true,"Paused":false,"ExitCode":0},
                 "Config":{"Labels":{"%s":"abc123","other":"x"}}}
                """.formatted(RunCommand.SPEC_LABEL));

        assertTrue(snapshot.exists());
        assertTrue(snapshot.running());
        assertEquals(2, snapshot.restartCount());
        assertEquals("abc123", snapshot.specLabel());
        assertFalse(snapshot.paused());
    }

    @Test
    void readsAPausedOrStoppedContainer() throws Exception {
        ContainerSnapshot paused = DockerApiJson.snapshot("""
                {"State":{"Running":true,"Paused":true,"ExitCode":0},"Config":{"Labels":null}}
                """);
        ContainerSnapshot crashed = DockerApiJson.snapshot("""
                {"State":{"Running":false,"Paused":false,"ExitCode":137},"Config":{}}
                """);

        assertTrue(paused.paused());
        assertNull(paused.specLabel());
        assertFalse(crashed.running());
        assertEquals(137, crashed.exitCode());
        assertFalse(crashed.stoppedCleanly());
    }

    @Test
    void readsWhenAContainerFinished() throws Exception {
        ContainerSnapshot stopped = DockerApiJson.snapshot("""
                {"State":{"Running":false,"ExitCode":0,"FinishedAt":"2026-10-16T19:04:56.075559205Z"},"Config":{}}
                """);
        ContainerSnapshot unreadable = DockerApiJson.snapshot("""
                {"State":{"Running":false,"ExitCode":0,"FinishedAt":"soon"},"Config":{}}
                """);

        assertTrue(stopped.stoppedBefore(java.time.Instant.parse("2026-10-16T19:05:00Z")));
        assertFalse(stopped.stoppedBefore(java.time.Instant.parse("2026-10-16T19:04:00Z")));
        assertFalse(unreadable.stoppedBefore(java.time.Instant.parse("2030-01-01T00:00:00Z")));
    }

    @Test
    void computesCpuAndMemoryLikeDockerStats() throws Exception {
        ContainerStats stats = DockerApiJson.stats("""
                {"cpu_stats":{"cpu_usage":{"total_usage":3000000000},"system_cpu_usage":110000000000,"online_cpus":4},
                 "precpu_stats":{"cpu_usage":{"total_usage":2000000000},"system_cpu_usage":100000000000},
                 "memory_stats":{"usage":2147483648,"limit":8589934592,"stats":{"inactive_file":536870912}}}
                """);

        assertEquals(40.0, stats.cpuPercent());
        assertEquals(1536, stats.memoryUsedMb());
        assertEquals(8192, stats.memoryLimitMb());
    }

    @Test
    void aFirstSampleWithoutHistoryReadsAsNoCpu() throws Exception {
        ContainerStats stats = DockerApiJson.stats("""
                {"cpu_stats":{"cpu_usage":{"total_usage":5}},"precpu_stats":{},"memory_stats":{}}
                """);

        assertEquals(0.0, stats.cpuPercent());
        assertEquals(0, stats.memoryUsedMb());
    }

    private static final String FIRST_ONE_SHOT = """
            {"id":"abc","cpu_stats":{"cpu_usage":{"total_usage":2000000000},"system_cpu_usage":100000000000,
             "online_cpus":4},"precpu_stats":{"cpu_usage":{"total_usage":0}},
             "memory_stats":{"usage":2147483648,"limit":8589934592,"stats":{"inactive_file":536870912}}}
            """;

    private static final String SECOND_ONE_SHOT = """
            {"id":"abc","cpu_stats":{"cpu_usage":{"total_usage":3000000000},"system_cpu_usage":110000000000,
             "online_cpus":4},"precpu_stats":{"cpu_usage":{"total_usage":0}},
             "memory_stats":{"usage":3221225472,"limit":8589934592,"stats":{"inactive_file":536870912}}}
            """;

    @Test
    void aOneShotSampleTakesItsCpuFromTheSampleBefore() throws Exception {
        DockerApiJson.StatsReading first = DockerApiJson.stats(FIRST_ONE_SHOT, null);
        DockerApiJson.StatsReading second = DockerApiJson.stats(SECOND_ONE_SHOT, first.cpu());

        assertEquals(0.0, first.stats().cpuPercent());
        assertEquals(1536, first.stats().memoryUsedMb());
        assertEquals(40.0, second.stats().cpuPercent());
        assertEquals(2560, second.stats().memoryUsedMb());
        assertEquals(8192, second.stats().memoryLimitMb());
    }

    @Test
    void aRecreatedContainerStartsOverInsteadOfComparingWithTheOldOne() throws Exception {
        DockerApiJson.StatsReading old = DockerApiJson.stats(FIRST_ONE_SHOT.replace("\"abc\"", "\"old\""), null);

        DockerApiJson.StatsReading fresh = DockerApiJson.stats(SECOND_ONE_SHOT, old.cpu());

        assertEquals(0.0, fresh.stats().cpuPercent());
        assertEquals("abc", fresh.cpu().id());
    }

    @Test
    void aSampleAtTheSameInstantRepeatsTheLastReading() throws Exception {
        DockerApiJson.StatsReading first = DockerApiJson.stats(FIRST_ONE_SHOT, null);
        DockerApiJson.StatsReading second = DockerApiJson.stats(SECOND_ONE_SHOT, first.cpu());

        DockerApiJson.StatsReading again = DockerApiJson.stats(SECOND_ONE_SHOT, second.cpu());

        assertEquals(40.0, again.stats().cpuPercent());
        assertEquals(second.cpu(), again.cpu());
    }

    @Test
    void joinsTheStreamsOfMultiplexedLogs() throws Exception {
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        frame(body, 1, "[init] Starting\n");
        frame(body, 2, "WARN something\n");

        assertEquals("[init] Starting\nWARN something\n", DockerApiJson.logText(body.toByteArray()));
        assertEquals(
                "plain tty output\n", DockerApiJson.logText("plain tty output\n".getBytes(StandardCharsets.UTF_8)));
    }

    private static void frame(ByteArrayOutputStream body, int stream, String text) {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        body.write(stream);
        body.write(0);
        body.write(0);
        body.write(0);
        body.write((bytes.length >>> 24) & 0xff);
        body.write((bytes.length >>> 16) & 0xff);
        body.write((bytes.length >>> 8) & 0xff);
        body.write(bytes.length & 0xff);
        body.writeBytes(bytes);
    }
}
