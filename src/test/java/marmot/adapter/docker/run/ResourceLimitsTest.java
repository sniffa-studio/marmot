package marmot.adapter.docker.run;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import marmot.domain.container.ContainerSpec;
import marmot.domain.container.ResourceLimits;

class ResourceLimitsTest {
    private static final ResourceLimits LIMITS = new ResourceLimits(2, 4, 2048, 4096, 8);

    private static ContainerSpec paper(int memoryMb, String template, Map<String, String> env) {
        return new ContainerSpec(
                "lobby-1",
                "itzg/minecraft-server",
                25566,
                25565,
                25576,
                "secret",
                "PAPER",
                "LATEST",
                false,
                "/var/lib/marmot/servers/lobby-1",
                memoryMb,
                env,
                template);
    }

    private static String after(List<String> command, String flag) {
        return command.get(command.indexOf(flag) + 1);
    }

    @Test
    void roundsGetFewerCoresThanStaticServers() {
        List<String> round = RunCommand.build(paper(3072, "bedwars", Map.of()), "", LIMITS);
        List<String> lobby = RunCommand.build(paper(3072, "", Map.of()), "", LIMITS);

        assertEquals("2", after(round, "--cpus"));
        assertEquals("4", after(lobby, "--cpus"));
        assertEquals("4096", after(lobby, "--pids-limit"));
    }

    @Test
    void cpusNeverExceedTheHost() {
        ResourceLimits small = new ResourceLimits(2, 4, 0, 0, 3);

        assertEquals("3", after(RunCommand.build(paper(3072, "", Map.of()), "", small), "--cpus"));
    }

    @Test
    void halfCoresAreWrittenPlainly() {
        assertEquals("1.5", ResourceLimits.format(1.5));
        assertEquals("2", ResourceLimits.format(2.0));
    }

    @Test
    void aServerWithoutMemoryGetsTheDefaultCap() {
        List<String> command = RunCommand.build(paper(0, "", Map.of()), "", LIMITS);

        assertEquals("2048m", after(command, "-m"));
        assertEquals("2048m", after(command, "--memory-swap"));
        assertTrue(command.stream().noneMatch(arg -> arg.startsWith("MEMORY=")));
    }

    @Test
    void aServerWithItsOwnMemoryKeepsIt() {
        List<String> command = RunCommand.build(paper(3072, "", Map.of()), "", LIMITS);

        assertEquals(1, command.stream().filter("-m"::equals).count());
        assertEquals("3072m", after(command, "-m"));
        assertEquals("3072m", after(command, "--memory-swap"));
    }

    @Test
    void aHeapSetThroughEnvIsNotCappedByTheDefault() {
        assertFalse(LIMITS.defaultsMemory(paper(0, "", Map.of("MEMORY", "6G"))));
        assertFalse(LIMITS.defaultsMemory(paper(0, "", Map.of("JVM_OPTS", "-Xmx6G"))));
    }

    @Test
    void proxiesAreNeverGivenADefaultCap() {
        ContainerSpec proxy = new ContainerSpec(
                "proxy-1",
                "itzg/mc-proxy",
                25565,
                25577,
                0,
                null,
                "VELOCITY",
                "LATEST",
                true,
                "/var/lib/marmot/servers/proxy-1",
                0,
                Map.of());

        assertFalse(LIMITS.defaultsMemory(proxy));
    }

    @Test
    void noLimitsAddNothing() {
        List<String> command = RunCommand.build(paper(0, "", Map.of()), "", ResourceLimits.NONE);

        assertFalse(command.contains("--cpus"));
        assertFalse(command.contains("--pids-limit"));
        assertFalse(command.contains("-m"));
    }
}
