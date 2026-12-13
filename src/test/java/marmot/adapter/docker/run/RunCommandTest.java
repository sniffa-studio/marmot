package marmot.adapter.docker.run;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import marmot.config.ServerOperator;
import marmot.domain.container.ContainerSpec;
import marmot.domain.container.ResourceLimits;

class RunCommandTest {
    private static final String OPS = "Notch:069a79f4-44e9-4726-a5be-fca90e38aaf5";

    @Test
    void extraEnvIsAppliedAfterTheDefaultItOverrides() {
        List<String> command = command(spec(Map.of("VIEW_DISTANCE", "12")));

        assertTrue(
                indexOfEnv(command, "VIEW_DISTANCE=12") > indexOfEnv(command, "VIEW_DISTANCE=6"),
                "override must come after the default: " + command);
    }

    @Test
    void extraEnvCanAddKeysTheAgentNeverSets() {
        List<String> command = command(spec(Map.of("MAX_PLAYERS", "200")));

        assertTrue(command.contains("MAX_PLAYERS=200"));
    }

    @Test
    void noExtraEnvLeavesTheDefaultsAlone() {
        List<String> command = command(spec(Map.of()));

        assertEquals(
                1, command.stream().filter(a -> a.startsWith("VIEW_DISTANCE=")).count());
        assertTrue(command.contains("VIEW_DISTANCE=6"));
    }

    @Test
    void extraEnvStillEndsBeforeTheImageArgument() {
        List<String> command = command(spec(Map.of("MAX_PLAYERS", "200")));

        assertEquals("itzg/minecraft-server", command.get(command.size() - 1));
    }

    @Test
    void proxiesGetNoGameServerDefaultsToOverride() {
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
                Map.of("SOME_PROXY_SETTING", "x"));

        List<String> command = command(proxy);

        assertTrue(command.stream().noneMatch(a -> a.startsWith("VIEW_DISTANCE=")));
        assertTrue(command.stream().noneMatch(a -> a.startsWith("EULA=")));
        assertTrue(command.contains("SOME_PROXY_SETTING=x"));
    }

    @Test
    void anExposedServerListensEverywhereInOnlineMode() {
        ContainerSpec lobby = new ContainerSpec(
                        "lobby",
                        "itzg/minecraft-server",
                        25565,
                        25565,
                        0,
                        null,
                        "PAPER",
                        "LATEST",
                        false,
                        "/var/lib/marmot/servers/lobby",
                        0,
                        Map.of())
                .exposedPublicly();

        List<String> command = command(lobby);

        assertTrue(command.contains("25565:25565"), command.toString());
        assertFalse(command.contains("127.0.0.1:25565:25565"), command.toString());
        assertTrue(command.contains("ONLINE_MODE=TRUE"), command.toString());
        assertFalse(command.contains("ONLINE_MODE=FALSE"), command.toString());
        assertFalse(command.contains("NETWORK_COMPRESSION_THRESHOLD=-1"), command.toString());
    }

    @Test
    void aServerBehindAProxyOnlyListensOnLoopbackInOfflineMode() {
        ContainerSpec lobby = new ContainerSpec(
                "lobby",
                "itzg/minecraft-server",
                25566,
                25565,
                0,
                null,
                "PAPER",
                "LATEST",
                false,
                "/var/lib/marmot/servers/lobby",
                0,
                Map.of());

        List<String> command = command(lobby);

        assertTrue(command.contains("127.0.0.1:25566:25565"), command.toString());
        assertTrue(command.contains("ONLINE_MODE=FALSE"), command.toString());
    }

    @Test
    void exposingAServerChangesItsFingerprint() {
        ContainerSpec lobby = new ContainerSpec(
                "lobby",
                "itzg/minecraft-server",
                25565,
                25565,
                0,
                null,
                "PAPER",
                "LATEST",
                false,
                "/var/lib/marmot/servers/lobby",
                0,
                Map.of());

        assertNotEquals(lobby.fingerprint(), lobby.exposedPublicly().fingerprint());
    }

    @Test
    void theContainerJoinsTheConfiguredNetwork() {
        ContainerSpec lobby = new ContainerSpec(
                "lobby",
                "itzg/minecraft-server",
                25565,
                25565,
                0,
                null,
                "PAPER",
                "LATEST",
                false,
                "/var/lib/marmot/servers/lobby",
                0,
                Map.of());

        List<String> command = RunCommand.build(lobby, "", ResourceLimits.NONE, "img", "games");

        assertEquals("games", command.get(command.indexOf("--network") + 1));
        assertEquals("marmot.spec=" + lobby.fingerprint(), command.get(command.indexOf("--label") + 1));
    }

    @Test
    void theProxyAlsoPublishesItsPortForVoiceOverUdp() {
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

        List<String> command = command(proxy);

        assertTrue(command.contains("25565:25577"), "tcp missing from " + command);
        assertTrue(command.contains("25565:25577/udp"), "udp missing from " + command);
        assertTrue(command.stream().noneMatch(a -> a.startsWith("25577:")),
                "a proxy must not take the host port 25577 as well: " + command);
    }

    @Test
    void gameServersRunWithCompactHeadersAndNoBackendCompression() {
        List<String> command = command(spec(Map.of()));

        assertTrue(command.stream()
                .anyMatch(a -> a.startsWith("JVM_XX_OPTS=")
                        && a.contains("-XX:+UseCompactObjectHeaders")
                        && a.contains("-XX:+IgnoreUnrecognizedVMOptions")));
        assertTrue(command.contains("NETWORK_COMPRESSION_THRESHOLD=-1"));
    }

    @Test
    void extraEnvCanTurnBackendCompressionBackOn() {
        List<String> command = command(spec(Map.of("NETWORK_COMPRESSION_THRESHOLD", "256")));

        assertTrue(indexOfEnv(command, "NETWORK_COMPRESSION_THRESHOLD=256")
                > indexOfEnv(command, "NETWORK_COMPRESSION_THRESHOLD=-1"));
    }

    @Test
    void containerLogsAreRotated() {
        List<String> command = command(spec(Map.of()));

        assertTrue(command.contains("max-size=50m"), "log size cap missing from " + command);
        assertEquals("json-file", command.get(command.indexOf("--log-driver") + 1));
    }

    @Test
    void gameServersPublishNoUdp() {
        assertTrue(command(spec(Map.of())).stream().noneMatch(a -> a.endsWith("/udp")));
    }

    @Test
    void minestomGetsNoneOfTheImageManagedSettings() {
        List<String> command = command(minestom(Map.of()));

        assertTrue(command.stream().noneMatch(a -> a.startsWith("EULA=")));
        assertTrue(command.stream().noneMatch(a -> a.startsWith("TYPE=")));
        assertTrue(command.stream().noneMatch(a -> a.startsWith("VERSION=")));
        assertTrue(command.stream().noneMatch(a -> a.startsWith("MEMORY=")));
        assertTrue(command.stream().noneMatch(a -> a.startsWith("VIEW_DISTANCE=")));
    }

    @Test
    void minestomStartsItsOwnJarAfterTheImage() {
        List<String> command = command(minestom(Map.of()));

        int image = command.indexOf("eclipse-temurin:25-jre");
        assertTrue(image >= 0, "image missing from " + command);
        assertEquals(
                List.of(
                        "java",
                        "-XX:+IgnoreUnrecognizedVMOptions",
                        "-XX:+UseCompactObjectHeaders",
                        "-XX:+UseTransparentHugePages",
                        "-Xmx1536m",
                        "-jar",
                        "/data/server.jar"),
                command.subList(image + 1, command.size()));
    }

    @Test
    void minestomRunsInsideItsDataDirectoryAsTheDeployedFilesOwner() {
        List<String> command = command(minestom(Map.of()));

        assertEquals("/data", command.get(command.indexOf("-w") + 1));
        assertEquals("1000:1000", command.get(command.indexOf("--user") + 1));
    }

    @Test
    void minestomStillCarriesExtraEnvBecauseThatIsHowItLearnsTheProxySecret() {
        List<String> command = command(minestom(Map.of("VELOCITY_SECRET", "abc")));

        assertTrue(command.contains("VELOCITY_SECRET=abc"));
        assertTrue(command.indexOf("VELOCITY_SECRET=abc") < command.indexOf("eclipse-temurin:25-jre"));
    }

    @Test
    void gameServersGetTheConfiguredOperators() {
        List<String> command = RunCommand.build(spec(Map.of()), "alice:uuid-a,bob:uuid-b");

        assertTrue(command.contains("OPS=alice:uuid-a,bob:uuid-b"));
    }

    @Test
    void noConfiguredOperatorsSetsNoOps() {
        List<String> command = RunCommand.build(spec(Map.of()), "");

        assertTrue(command.stream().noneMatch(a -> a.startsWith("OPS=")));
    }

    @Test
    void operatorsAreJoinedAsNameColonUuid() {
        assertEquals(
                "alice:uuid-a,bob:uuid-b",
                RunCommand.formatOps(
                        List.of(new ServerOperator("alice", "uuid-a"), new ServerOperator("bob", "uuid-b"))));
        assertEquals("", RunCommand.formatOps(List.of()));
    }

    @Test
    void containersAreLabelledWithTheirFingerprintAndJoinTheMarmotNetwork() {
        ContainerSpec spec = spec(Map.of());
        List<String> command = command(spec);

        assertEquals("marmot.spec=" + spec.fingerprint(), command.get(command.indexOf("--label") + 1));
        assertEquals("marmot", command.get(command.indexOf("--network") + 1));
    }

    @Test
    void anOverrideWithTheAgentsOwnValueIsNotAWarning() {
        List<ILoggingEvent> warnings = warningsWhile(() -> RunCommand.build(
                named("same-1", Map.of("EULA", "true", "ONLINE_MODE", "false", "ENFORCE_SECURE_PROFILE", "FALSE")),
                OPS));

        assertEquals(List.of(), warnings);
    }

    @Test
    void aDifferingOverrideIsWarnedAboutOncePerServerAndKey() {
        ContainerSpec spec = named("differs-1", Map.of("ONLINE_MODE", "TRUE"));

        List<ILoggingEvent> warnings = warningsWhile(() -> {
            RunCommand.build(spec, OPS);
            RunCommand.build(spec, OPS);
            RunCommand.build(named("differs-2", Map.of("ONLINE_MODE", "TRUE")), OPS);
        });

        assertEquals(2, warnings.size(), warnings.toString());
        assertTrue(warnings.get(0).getFormattedMessage().contains("differs-1"));
        assertTrue(warnings.get(1).getFormattedMessage().contains("differs-2"));
    }

    @Test
    void aKeyTheAgentDoesNotSetForThisServerIsNoOverride() {
        ContainerSpec proxy = new ContainerSpec(
                "proxy-env-1",
                "itzg/mc-proxy",
                25565,
                25577,
                0,
                null,
                "VELOCITY",
                "LATEST",
                true,
                "/var/lib/marmot/servers/proxy-env-1",
                0,
                Map.of("ONLINE_MODE", "TRUE"));

        List<ILoggingEvent> warnings = warningsWhile(() -> RunCommand.build(proxy, OPS));

        assertEquals(List.of(), warnings);
    }

    @Test
    void theAgentsOwnValueIsTheLastOneSetBeforeTheOverride() {
        assertEquals(
                "FALSE",
                RunCommand.envValue(
                        List.of("docker", "run", "-e", "ONLINE_MODE=FALSE", "--name", "ONLINE_MODE=x"), "ONLINE_MODE"));
        assertNull(RunCommand.envValue(List.of("docker", "run", "-e", "EULA=TRUE"), "ONLINE_MODE"));
    }

    private static List<ILoggingEvent> warningsWhile(Runnable action) {
        Logger logger = (Logger) LoggerFactory.getLogger(RunCommand.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            action.run();
        } finally {
            logger.detachAppender(appender);
        }
        return appender.list.stream()
                .filter(event -> event.getLevel() == Level.WARN)
                .toList();
    }

    private static ContainerSpec named(String name, Map<String, String> extraEnv) {
        return new ContainerSpec(
                name,
                "itzg/minecraft-server",
                25566,
                25565,
                25576,
                "secret",
                "PAPER",
                "LATEST",
                false,
                "/var/lib/marmot/servers/" + name,
                3072,
                extraEnv);
    }

    private static List<String> command(ContainerSpec spec) {
        return RunCommand.build(spec, OPS);
    }

    private static ContainerSpec minestom(Map<String, String> extraEnv) {
        return new ContainerSpec(
                "lobby-1",
                "eclipse-temurin:25-jre",
                25567,
                25565,
                0,
                null,
                "MINESTOM",
                "LATEST",
                false,
                "/var/lib/marmot/servers/lobby-1",
                2048,
                extraEnv);
    }

    private static ContainerSpec spec(Map<String, String> extraEnv) {
        return new ContainerSpec(
                "gameshow-1",
                "itzg/minecraft-server",
                25566,
                25565,
                25576,
                "secret",
                "PAPER",
                "LATEST",
                false,
                "/var/lib/marmot/servers/gameshow-1",
                3072,
                extraEnv);
    }

    private static int indexOfEnv(List<String> command, String envArg) {
        int index = command.indexOf(envArg);
        assertTrue(index >= 0, envArg + " not found in " + command);
        return index;
    }

    @Test
    void dynamicContainersAreNotRestartedByDocker() {
        ContainerSpec dynamic = new ContainerSpec(
                "race-1",
                "img",
                25700,
                25565,
                0,
                null,
                "PAPER",
                "26.2",
                false,
                "/var/lib/marmot/run/race-1",
                2048,
                java.util.Map.of(),
                "race");
        ContainerSpec still = new ContainerSpec(
                "lobby-1",
                "img",
                25565,
                25565,
                0,
                null,
                "PAPER",
                "26.2",
                false,
                "/var/lib/marmot/servers/lobby-1",
                2048,
                java.util.Map.of(),
                "");

        org.junit.jupiter.api.Assertions.assertEquals("no", restartPolicyOf(command(dynamic)));
        org.junit.jupiter.api.Assertions.assertEquals("unless-stopped", restartPolicyOf(command(still)));
    }

    @Test
    void roundsSkipTheNetherAndWaitForNoChunkWrites() {
        ContainerSpec dynamic = new ContainerSpec(
                "race-1",
                "img",
                25700,
                25565,
                0,
                null,
                "PAPER",
                "26.2",
                false,
                "/var/lib/marmot/run/race-1",
                2048,
                java.util.Map.of(),
                "race");
        ContainerSpec still = new ContainerSpec(
                "lobby-1",
                "img",
                25565,
                25565,
                0,
                null,
                "PAPER",
                "26.2",
                false,
                "/var/lib/marmot/servers/lobby-1",
                2048,
                java.util.Map.of(),
                "");

        assertTrue(command(dynamic).contains("ALLOW_NETHER=false"));
        assertTrue(command(dynamic).contains("SYNC_CHUNK_WRITES=false"));
        org.junit.jupiter.api.Assertions.assertFalse(command(still).contains("ALLOW_NETHER=false"));
    }

    @Test
    void roundsSkipTheSlowImageSetup() {
        ContainerSpec dynamic = new ContainerSpec(
                "race-1",
                "img",
                25700,
                25565,
                0,
                null,
                "PAPER",
                "26.2",
                false,
                "/var/lib/marmot/run/race-1",
                2048,
                java.util.Map.of(),
                "race");
        ContainerSpec still = new ContainerSpec(
                "lobby-1",
                "img",
                25565,
                25565,
                0,
                null,
                "PAPER",
                "26.2",
                false,
                "/var/lib/marmot/servers/lobby-1",
                2048,
                java.util.Map.of(),
                "");

        assertTrue(command(dynamic).contains("SKIP_DOWNLOAD_DEFAULTS=true"));
        assertTrue(command(dynamic).stream().noneMatch(a -> a.startsWith("OPS=")));
        assertTrue(command(still).contains("OPS=" + OPS));
        org.junit.jupiter.api.Assertions.assertFalse(command(still).contains("SKIP_DOWNLOAD_DEFAULTS=true"));
    }

    @Test
    void dynamicContainersYieldTheCpuToStaticOnes() {
        ContainerSpec dynamic = new ContainerSpec(
                "race-1",
                "img",
                25700,
                25565,
                0,
                null,
                "PAPER",
                "26.2",
                false,
                "/var/lib/marmot/run/race-1",
                2048,
                java.util.Map.of(),
                "race");
        ContainerSpec still = new ContainerSpec(
                "event-1",
                "img",
                25565,
                25565,
                0,
                null,
                "PAPER",
                "26.2",
                false,
                "/var/lib/marmot/servers/event-1",
                2048,
                java.util.Map.of(),
                "");

        java.util.List<String> dynamicCommand = command(dynamic);
        org.junit.jupiter.api.Assertions.assertEquals(
                String.valueOf(RunCommand.DYNAMIC_CPU_SHARES),
                dynamicCommand.get(dynamicCommand.indexOf("--cpu-shares") + 1));
        org.junit.jupiter.api.Assertions.assertFalse(command(still).contains("--cpu-shares"));
    }

    @Test
    void aCachedPaperJarIsMountedReadOnlyAndUsed() {
        ContainerSpec round = new ContainerSpec(
                        "race-1",
                        "img",
                        25700,
                        25565,
                        0,
                        null,
                        "PAPER",
                        "26.2",
                        false,
                        "/var/lib/marmot/run/race-1",
                        2048,
                        Map.of(),
                        "race")
                .withPaperJar("/var/lib/marmot/cache/paper/paper-26.2-41.jar");

        List<String> command = command(round);

        assertTrue(
                command.contains("/var/lib/marmot/cache/paper/paper-26.2-41.jar:/marmot-cache/paper-26.2-41.jar:ro"),
                command.toString());
        assertTrue(command.contains("PAPER_CUSTOM_JAR=/marmot-cache/paper-26.2-41.jar"), command.toString());
    }

    @Test
    void anAotCacheIsMountedReadOnlyAndGivenToTheJvm() {
        ContainerSpec round = new ContainerSpec(
                        "race-1",
                        "img",
                        25700,
                        25565,
                        0,
                        null,
                        "PAPER",
                        "26.2",
                        false,
                        "/var/lib/marmot/run/race-1",
                        2048,
                        Map.of(),
                        "race")
                .withPaperJar("/var/lib/marmot/cache/paper/paper-26.2-41.jar", "/var/lib/marmot/cache/paper/paper-26.2-41.aot");

        List<String> command = command(round);

        assertTrue(
                command.contains("/var/lib/marmot/cache/paper/paper-26.2-41.aot:/marmot-cache/paper-26.2-41.aot:ro"),
                command.toString());
        assertTrue(
                command.stream()
                        .anyMatch(arg -> arg.startsWith("JVM_XX_OPTS=")
                                && arg.endsWith(" -XX:AOTCache=/marmot-cache/paper-26.2-41.aot")),
                command.toString());
    }

    @Test
    void withoutAnAotCacheTheJvmIsNotToldAboutOne() {
        ContainerSpec round = new ContainerSpec(
                        "race-1",
                        "img",
                        25700,
                        25565,
                        0,
                        null,
                        "PAPER",
                        "26.2",
                        false,
                        "/var/lib/marmot/run/race-1",
                        2048,
                        Map.of(),
                        "race")
                .withPaperJar("/var/lib/marmot/cache/paper/paper-26.2-41.jar");

        assertTrue(command(round).stream().noneMatch(arg -> arg.contains("AOTCache") || arg.endsWith(".aot:ro")));
    }

    @Test
    void anAotCacheDoesNotRecreateRunningRounds() {
        ContainerSpec round = new ContainerSpec(
                "race-1",
                "img",
                25700,
                25565,
                0,
                null,
                "PAPER",
                "26.2",
                false,
                "/var/lib/marmot/run/race-1",
                2048,
                Map.of(),
                "race");

        assertEquals(
                round.fingerprint(),
                round.withPaperJar(
                                "/var/lib/marmot/cache/paper/paper-26.2-41.jar",
                                "/var/lib/marmot/cache/paper/paper-26.2-41.aot")
                        .fingerprint());
    }

    @Test
    void withoutACachedJarTheImageDownloadsPaperItself() {
        ContainerSpec round = new ContainerSpec(
                "race-1",
                "img",
                25700,
                25565,
                0,
                null,
                "PAPER",
                "26.2",
                false,
                "/var/lib/marmot/run/race-1",
                2048,
                Map.of(),
                "race");

        assertTrue(command(round).stream().noneMatch(arg -> arg.startsWith("PAPER_CUSTOM_JAR=")));
    }

    @Test
    void theCachedJarDoesNotChangeTheFingerprint() {
        ContainerSpec round = new ContainerSpec(
                "race-1",
                "img",
                25700,
                25565,
                0,
                null,
                "PAPER",
                "26.2",
                false,
                "/var/lib/marmot/run/race-1",
                2048,
                Map.of(),
                "race");

        assertEquals(
                round.fingerprint(),
                round.withPaperJar("/var/lib/marmot/cache/paper/paper-26.2-41.jar").fingerprint());
    }

    private static String restartPolicyOf(java.util.List<String> command) {
        return command.get(command.indexOf("--restart") + 1);
    }
}
