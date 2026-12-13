package marmot.adapter.status;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import marmot.domain.status.RunState;
import marmot.domain.status.ServerStatus;

class JsonStatusRepositoryTest {
    @TempDir
    Path tempDir;

    @Test
    void retryCountSurvivesARestart() {
        Path file = tempDir.resolve("status.json");
        new JsonStatusRepository(file).update("server-1", new ServerStatus(RunState.FAILED, 5, "boom"));

        ServerStatus restored = new JsonStatusRepository(file).get("server-1");

        assertEquals(RunState.FAILED, restored.state());
        assertEquals(5, restored.attempts());
        assertEquals("boom", restored.lastLogs());
    }

    @Test
    void removedServersStayRemovedAfterARestart() {
        Path file = tempDir.resolve("status.json");
        JsonStatusRepository store = new JsonStatusRepository(file);
        store.update("server-1", new ServerStatus(RunState.RUNNING, 1));
        store.remove("server-1");

        assertNull(new JsonStatusRepository(file).get("server-1"));
    }

    @Test
    void missingFileStartsEmptyInsteadOfFailing() {
        assertNull(new JsonStatusRepository(tempDir.resolve("never-written.json")).get("server-1"));
    }

    @Test
    void corruptFileDegradesToEmptyInsteadOfCrashingTheAgent() throws Exception {
        Path file = tempDir.resolve("status.json");
        Files.writeString(file, "{ this is not json");

        assertNull(new JsonStatusRepository(file).get("server-1"));
    }

    @Test
    void createsMissingParentDirectories() {
        Path file = tempDir.resolve("nested/dir/status.json");
        new JsonStatusRepository(file).update("server-1", new ServerStatus(RunState.RUNNING, 2));

        assertEquals(2, new JsonStatusRepository(file).get("server-1").attempts());
    }

    @Test
    void readsFilesWrittenBeforeStartupTicksExisted(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("status.json");
        Files.writeString(file, "{\"server-1\":{\"state\":\"RUNNING\",\"attempts\":2,\"lastLogs\":\"boom\"}}");

        ServerStatus restored = new JsonStatusRepository(file).get("server-1");

        assertEquals(2, restored.attempts());
        assertEquals(0, restored.startupTicks());
        assertEquals("boom", restored.lastLogs());
    }

    @Test
    void writesTheSameJsonLayoutAsBeforeSoAnOlderAgentCanReadIt() throws Exception {
        Path file = tempDir.resolve("status.json");
        new JsonStatusRepository(file).update("server-1", new ServerStatus(RunState.FAILED, 5, "boom", 3, 1_700_000));

        assertEquals(
                "{\"server-1\":{\"state\":\"FAILED\",\"attempts\":5,\"lastLogs\":\"boom\","
                        + "\"startupTicks\":3,\"failedAtMillis\":1700000}}",
                Files.readString(file));
    }

    @Test
    void readsAFileWrittenByTheCurrentLiveAgent() throws Exception {
        Path file = tempDir.resolve("status.json");
        Files.writeString(
                file,
                "{\"server-1\":{\"state\":\"RUNNING\",\"attempts\":0,\"lastLogs\":null,"
                        + "\"startupTicks\":0,\"failedAtMillis\":0},"
                        + "\"server-2\":{\"state\":\"FAILED\",\"attempts\":5,\"lastLogs\":\"boom\","
                        + "\"startupTicks\":9,\"failedAtMillis\":1700000}}");

        JsonStatusRepository restored = new JsonStatusRepository(file);

        assertEquals(new ServerStatus(RunState.RUNNING, 0, null, 0, 0), restored.get("server-1"));
        assertEquals(new ServerStatus(RunState.FAILED, 5, "boom", 9, 1_700_000), restored.get("server-2"));
    }
}
