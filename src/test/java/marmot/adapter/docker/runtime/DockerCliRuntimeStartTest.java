package marmot.adapter.docker.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import marmot.adapter.docker.run.ProcessRunner;
import marmot.adapter.docker.run.RunCommand;
import marmot.domain.container.ContainerSpec;
import marmot.domain.container.ImagePins;
import marmot.domain.container.ResourceLimits;

class DockerCliRuntimeStartTest {
    private final List<List<String>> calls = new ArrayList<>();

    private String failingVerb;

    private final ContainerSpec spec = new ContainerSpec(
            "race-1",
            "itzg/minecraft-server",
            25566,
            25565,
            25576,
            "secret",
            "PAPER",
            "LATEST",
            false,
            "/var/lib/marmot/servers/race-1",
            3072,
            Map.of());

    private DockerCliRuntime client() {
        return new DockerCliRuntime(List.of(), ResourceLimits.NONE, ImagePins.NONE, this::record);
    }

    private ProcessRunner.Result record(Duration timeout, String... command) {
        calls.add(List.of(command));
        boolean fails = failingVerb != null && command.length > 1 && command[1].equals(failingVerb);
        return new ProcessRunner.Result(fails ? 1 : 0, fails ? "boom" : "");
    }

    private List<String> verbs() {
        return calls.stream().map(call -> call.get(1)).toList();
    }

    @Test
    void startCreatesAndOnlyThenStarts() throws Exception {
        client().run(spec);

        assertEquals(List.of("create", "start"), verbs());
        assertEquals(List.of("docker", "start", "race-1"), calls.get(1));
    }

    @Test
    void aFailedStartRemovesTheCreatedContainerAndRethrows() {
        failingVerb = "start";

        assertThrows(IOException.class, () -> client().run(spec));

        assertEquals(List.of("create", "start", "rm"), verbs());
    }

    @Test
    void aFailedCreateLeavesAnExistingContainerOfThatNameAlone() {
        failingVerb = "create";

        assertThrows(IOException.class, () -> client().run(spec));

        assertEquals(List.of("create"), verbs());
    }

    @Test
    void theCreateCommandCarriesTheSpecLabel() throws Exception {
        client().run(spec);

        assertTrue(calls.get(0).stream().anyMatch(argument -> argument.startsWith(RunCommand.SPEC_LABEL + "=")));
    }

    @Test
    void specContainersListsOnlyLabelledOnes() throws Exception {
        DockerCliRuntime cli =
                new DockerCliRuntime(List.of(), ResourceLimits.NONE, ImagePins.NONE, (timeout, command) -> {
                    calls.add(List.of(command));
                    return new ProcessRunner.Result(0, "race-1\n\nlobby-1\n");
                });

        assertEquals(List.of("race-1", "lobby-1"), cli.specContainers());
        assertTrue(calls.get(0).contains("label=" + RunCommand.SPEC_LABEL));
    }
}
