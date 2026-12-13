package marmot.adapter.docker.json;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import marmot.domain.container.ContainerSnapshot;
import marmot.domain.container.ContainerStats;

class DockerOutputTest {
    @Test
    void inspectLinesBecomeSnapshotsKeyedByNameWithoutTheLeadingSlash() {
        String output = """
                /lobby-1\ttrue\t2\t0\t{"marmot.spec":"abc"}
                /race-1\tfalse\t0\t137\tnull
                """;

        Map<String, ContainerSnapshot> found = DockerOutput.parseInspect(output);

        assertEquals(
                Map.of(
                        "lobby-1", new ContainerSnapshot(true, true, 2, "abc", 0),
                        "race-1", new ContainerSnapshot(true, false, 0, null, 137)),
                found);
    }

    @Test
    void inspectSkipsLinesThatAreNotFiveFields() {
        String output = "Error: No such object: gone-1\n/lobby-1\ttrue\t0\t0\t{}\n\n";

        assertEquals(
                Map.of("lobby-1", new ContainerSnapshot(true, true, 0, null, 0)), DockerOutput.parseInspect(output));
    }

    @Test
    void thePausedFlagIsReadWhenDockerSendsIt() {
        String output = "/race-1\ttrue\t0\t0\ttrue\t{\"marmot.spec\":\"abc\"}\n";

        assertEquals(
                Map.of("race-1", new ContainerSnapshot(true, true, 0, "abc", 0, true)),
                DockerOutput.parseInspect(output));
    }

    @Test
    void specLabelIsReadFromTheLabelJson() {
        assertEquals("abc", DockerOutput.specLabelFrom("{\"other\":\"x\",\"marmot.spec\":\"abc\"}", "c"));
    }

    @Test
    void missingOrUnreadableLabelsMeanNoSpecLabel() {
        assertNull(DockerOutput.specLabelFrom(null, "c"));
        assertNull(DockerOutput.specLabelFrom("", "c"));
        assertNull(DockerOutput.specLabelFrom("null", "c"));
        assertNull(DockerOutput.specLabelFrom("{}", "c"));
        assertNull(DockerOutput.specLabelFrom("{\"marmot.spec\":null}", "c"));
        assertNull(DockerOutput.specLabelFrom("{not json", "c"));
    }

    @Test
    void unreadableExitCodeCountsAsAFailure() {
        assertEquals(0, DockerOutput.parseExitCode("0"));
        assertEquals(143, DockerOutput.parseExitCode("143"));
        assertEquals(-1, DockerOutput.parseExitCode("<no value>"));
    }

    @Test
    void unreadableRestartCountCountsAsZero() {
        assertEquals(3, DockerOutput.parseRestartCount("3", "c"));
        assertEquals(0, DockerOutput.parseRestartCount("", "c"));
    }

    @Test
    void statsLineSplitsCpuAndMemory() {
        assertEquals(new ContainerStats(12.5, 1536, 4096), DockerOutput.parseStatsLine("12.50%|1.5GiB / 4GiB"));
    }

    @Test
    void statsLineWithoutMemoryFallsBackToZero() {
        assertEquals(new ContainerStats(3.0, 0, 0), DockerOutput.parseStatsLine("3%"));
        assertEquals(new ContainerStats(0, 0, 0), DockerOutput.parseStatsLine(""));
    }

    @Test
    void namedStatsAreKeptInOutputOrderAndSkipBlankLines() {
        Map<String, ContainerStats> byName =
                DockerOutput.parseNamedStats("lobby-1|1.00%|512MiB / 2GiB\n\nrace-1|50%|1GiB / 2GiB\nbroken-1\n");

        assertEquals(List.of("lobby-1", "race-1", "broken-1"), List.copyOf(byName.keySet()));
        assertEquals(new ContainerStats(1.0, 512, 2048), byName.get("lobby-1"));
        assertEquals(new ContainerStats(50.0, 1024, 2048), byName.get("race-1"));
        assertEquals(new ContainerStats(0, 0, 0), byName.get("broken-1"));
    }

    @Test
    void unreadablePercentIsZero() {
        assertEquals(0, DockerOutput.parsePercent("--"));
        assertEquals(7.25, DockerOutput.parsePercent(" 7.25% "));
    }

    @Test
    void sizesAreConvertedToMegabytes() {
        assertEquals(2048, DockerOutput.parseSizeToMb("2GiB"));
        assertEquals(300, DockerOutput.parseSizeToMb(" 300MiB "));
        assertEquals(2, DockerOutput.parseSizeToMb("2048KiB"));
        assertEquals(2000, DockerOutput.parseSizeToMb("2GB"));
        assertEquals(5, DockerOutput.parseSizeToMb("5MB"));
        assertEquals(3, DockerOutput.parseSizeToMb("3000kB"));
        assertEquals(1, DockerOutput.parseSizeToMb("1048576B"));
        assertEquals(42, DockerOutput.parseSizeToMb("42"));
        assertEquals(0, DockerOutput.parseSizeToMb("n/a"));
    }

    @Test
    void readsWhenAContainerFinishedFromTheCommandLine() {
        String output = "/race-1\tfalse\t0\t0\tfalse\t2026-10-16T19:04:56Z\t{\"marmot.spec\":\"abc\"}\n";

        ContainerSnapshot found = DockerOutput.parseInspect(output).get("race-1");

        assertEquals("abc", found.specLabel());
        assertEquals(java.time.Instant.parse("2026-10-16T19:04:56Z"), found.finishedAt());
    }
}
