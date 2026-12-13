package marmot.adapter.docker.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;
import marmot.adapter.docker.run.CommandRedaction;
import marmot.adapter.docker.run.ProcessRunner;

class DockerCliRuntimeTest {
    @Test
    void errorTextHidesEnvironmentValues() {
        List<String> shown = CommandRedaction.redacted(
                "docker",
                "run",
                "-d",
                "-e",
                "RCON_PASSWORD=hunter2",
                "--env",
                "SECRET=abc",
                "--env=TOKEN=xyz",
                "-e",
                "EULA=TRUE",
                "--name",
                "lobby");

        assertEquals(
                List.of(
                        "docker",
                        "run",
                        "-d",
                        "-e",
                        "RCON_PASSWORD=***",
                        "--env",
                        "SECRET=***",
                        "--env=TOKEN=***",
                        "-e",
                        "EULA=***",
                        "--name",
                        "lobby"),
                shown);
    }

    @Test
    void aMissingContainerIsAlreadyGone() {
        assertTrue(DockerCliRuntime.alreadyGone(
                new ProcessRunner.Result(1, "Error response from daemon: No such container: race-1\n")));
        assertFalse(DockerCliRuntime.alreadyGone(
                new ProcessRunner.Result(1, "Error response from daemon: cannot stop container: race-1\n")));
        assertFalse(DockerCliRuntime.alreadyGone(new ProcessRunner.Result(0, "race-1\n")));
    }
}
