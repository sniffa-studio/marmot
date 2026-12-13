package marmot.adapter.docker.run;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.time.Duration;
import org.junit.jupiter.api.Test;

class ProcessRunnerTest {
    @Test
    void returnsOutputAndExitCode() throws Exception {
        ProcessRunner.Result result = ProcessRunner.run(Duration.ofSeconds(10), "sh", "-c", "echo hello; exit 3");

        assertEquals(3, result.exitCode());
        assertEquals("hello\n", result.output());
    }

    @Test
    void stopsAHangingCommandAndHidesSecrets() {
        long started = System.nanoTime();

        IOException error = assertThrows(
                IOException.class,
                () -> ProcessRunner.run(Duration.ofMillis(300), "sh", "-c", "sleep 30", "-e", "RCON_PASSWORD=hunter2"));

        assertTrue(Duration.ofNanos(System.nanoTime() - started).toSeconds() < 10);
        assertTrue(error.getMessage().contains("did not finish"));
        assertTrue(error.getMessage().contains("RCON_PASSWORD=***"));
    }
}
