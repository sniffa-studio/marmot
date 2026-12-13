package marmot.reconcile.hook;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import marmot.domain.container.ContainerSpec;
import marmot.domain.server.DesiredServer;
import marmot.files.directory.ServerDirectories;
import marmot.testdata.DesiredServers;

class VelocityForwardingTest {
    private static final DesiredServer GAME = DesiredServers.aServer()
            .id("id-lobby")
            .clientProjectId("p")
            .image("img")
            .desiredState(DesiredServer.DesiredState.RUNNING)
            .port(25565)
            .containerName("lobby-1")
            .build();

    private static final DesiredServer PROXY = DesiredServers.aServer()
            .id("id-proxy")
            .clientProjectId("p")
            .image("img")
            .desiredState(DesiredServer.DesiredState.RUNNING)
            .port(25577)
            .containerName("proxy-1")
            .serverType("VELOCITY")
            .proxy(true)
            .build();

    private static final String FRESH = """
            proxies:
              bungee-cord:
                online-mode: true
              proxy-protocol: false
              velocity:
                enabled: false
                online-mode: true
                secret: ''
            scoreboards:
              save-empty-scoreboard-teams: true
            """;

    @Test
    void aFreshConfigGetsForwardingTurnedOn() {
        String patched = VelocityForwarding.patch(FRESH, "s3cret");

        assertTrue(patched.contains("    enabled: true"));
        assertTrue(patched.contains("    secret: 's3cret'"));
    }

    @Test
    void theBungeeCordBlockIsNotTouched() {
        String patched = VelocityForwarding.patch(FRESH, "s3cret");

        assertTrue(patched.contains("  bungee-cord:\n    online-mode: true"));
        assertTrue(patched.contains("  proxy-protocol: false"));
    }

    @Test
    void everythingOutsideTheBlockSurvives() {
        String patched = VelocityForwarding.patch(FRESH, "s3cret");

        assertTrue(patched.contains("scoreboards:"));
        assertTrue(patched.contains("  save-empty-scoreboard-teams: true"));
    }

    @Test
    void aConfigThatIsAlreadyRightIsLeftAlone() {
        String once = VelocityForwarding.patch(FRESH, "s3cret");

        assertEquals(once, VelocityForwarding.patch(once, "s3cret"));
    }

    @Test
    void aRotatedSecretReplacesTheOldOne() {
        String patched = VelocityForwarding.patch(VelocityForwarding.patch(FRESH, "old"), "new");

        assertTrue(patched.contains("secret: 'new'"));
        assertFalse(patched.contains("'old'"));
    }

    @Test
    void theSecretIsQuoted() {
        assertTrue(VelocityForwarding.patch(FRESH, "1234567890").contains("secret: '1234567890'"));
        assertTrue(VelocityForwarding.patch(FRESH, "a:b").contains("secret: 'a:b'"));
        assertTrue(VelocityForwarding.patch(FRESH, "it's").contains("secret: 'it''s'"));
    }

    @Test
    void aBlockMissingItsKeysGetsThemAdded() {
        String sparse = """
            proxies:
              velocity:
                online-mode: true
            """;

        String patched = VelocityForwarding.patch(sparse, "s3cret");

        assertTrue(patched.contains("    enabled: true"));
        assertTrue(patched.contains("    secret: 's3cret'"));
        assertTrue(patched.contains("    online-mode: true"));
    }

    @Test
    void aConfigWithNoVelocityBlockIsReportedRatherThanRewritten() {
        assertNull(VelocityForwarding.patch("settings:\n  something: true\n", "s3cret"));
    }

    @Test
    void aMissingFileIsWrittenFromScratch(@TempDir Path dataDir) throws Exception {
        assertTrue(VelocityForwarding.ensure(dataDir, "s3cret"));

        String written = Files.readString(dataDir.resolve(VelocityForwarding.CONFIG_PATH));
        assertTrue(written.contains("enabled: true"));
        assertTrue(written.contains("secret: 's3cret'"));
    }

    @Test
    void anExistingFileIsPatchedInPlace(@TempDir Path dataDir) throws Exception {
        Path config = dataDir.resolve(VelocityForwarding.CONFIG_PATH);
        Files.createDirectories(config.getParent());
        Files.writeString(config, FRESH);

        assertTrue(VelocityForwarding.ensure(dataDir, "s3cret"));

        String written = Files.readString(config);
        assertTrue(written.contains("enabled: true"));
        assertTrue(written.contains("scoreboards:"), "the rest of the file has to survive");
    }

    @Test
    void withoutASecretNothingIsWritten(@TempDir Path dataDir) throws Exception {
        assertFalse(VelocityForwarding.ensure(dataDir, null));
        assertFalse(VelocityForwarding.ensure(dataDir, "  "));

        assertFalse(Files.exists(dataDir.resolve(VelocityForwarding.CONFIG_PATH)));
    }

    @Test
    void theSecretIsReadFromTheProxyDirectory(@TempDir Path root) throws Exception {
        ServerDirectories directories = directories(root);
        Files.createDirectories(root.resolve("servers/proxy-1"));
        Files.writeString(root.resolve("servers/proxy-1/" + VelocityForwarding.SECRET_FILE), "s3cret\n");

        assertEquals("s3cret", VelocityForwarding.forwardingSecret(List.of(GAME, PROXY), directories));
    }

    @Test
    void withoutAProxyThereIsNoSecret(@TempDir Path root) throws Exception {
        ServerDirectories directories = directories(root);

        assertNull(VelocityForwarding.forwardingSecret(List.of(GAME), directories));
        assertNull(VelocityForwarding.forwardingSecret(List.of(GAME, PROXY), directories));
    }

    @Test
    void aGameServerGetsTheProxySecret(@TempDir Path root) throws Exception {
        ServerDirectories directories = directories(root);
        Files.createDirectories(root.resolve("servers/proxy-1"));
        Files.writeString(root.resolve("servers/proxy-1/" + VelocityForwarding.SECRET_FILE), "s3cret");

        VelocityForwarding.ensureReachableThroughProxy(GAME, List.of(GAME, PROXY), directories);

        String written = Files.readString(root.resolve("servers/lobby-1/" + VelocityForwarding.CONFIG_PATH));
        assertTrue(written.contains("secret: 's3cret'"));
    }

    @Test
    void proxiesAndMinestomServersAreLeftAlone(@TempDir Path root) throws Exception {
        ServerDirectories directories = directories(root);
        Files.createDirectories(root.resolve("servers/proxy-1"));
        Files.writeString(root.resolve("servers/proxy-1/" + VelocityForwarding.SECRET_FILE), "s3cret");
        DesiredServer minestom = DesiredServers.aServer()
                .id("id-minestom")
                .clientProjectId("p")
                .image("img")
                .desiredState(DesiredServer.DesiredState.RUNNING)
                .port(25567)
                .containerName("minestom-1")
                .serverType(ContainerSpec.MINESTOM)
                .build();

        VelocityForwarding.ensureReachableThroughProxy(PROXY, List.of(PROXY, minestom), directories);
        VelocityForwarding.ensureReachableThroughProxy(minestom, List.of(PROXY, minestom), directories);

        assertFalse(Files.exists(root.resolve("servers/proxy-1/" + VelocityForwarding.CONFIG_PATH)));
        assertFalse(Files.exists(root.resolve("servers/minestom-1/" + VelocityForwarding.CONFIG_PATH)));
    }

    @Test
    void aGameServerWithoutAProxySecretIsLeftAlone(@TempDir Path root) {
        VelocityForwarding.ensureReachableThroughProxy(GAME, List.of(GAME, PROXY), directories(root));

        assertFalse(Files.exists(root.resolve("servers/lobby-1/" + VelocityForwarding.CONFIG_PATH)));
    }

    private static ServerDirectories directories(Path root) {
        return new ServerDirectories(
                root.resolve("servers").toString(),
                root.resolve("run").toString(),
                root.resolve("templates").toString());
    }

    @Test
    void aSymlinkedConfigDirectoryIsNotFollowed(@TempDir Path dataDir, @TempDir Path host) throws Exception {
        Files.createSymbolicLink(dataDir.resolve("config"), host);

        assertThrows(IOException.class, () -> VelocityForwarding.ensure(dataDir, "s3cret"));
        assertFalse(Files.exists(host.resolve("paper-global.yml")));
    }

    @Test
    void aSymlinkedSecretIsNotReadFromTheProxyDirectory(@TempDir Path root, @TempDir Path host) throws Exception {
        ServerDirectories directories = directories(root);
        Files.createDirectories(root.resolve("servers/proxy-1"));
        Path hostFile = Files.writeString(host.resolve("shadow"), "root:secret");
        Files.createSymbolicLink(root.resolve("servers/proxy-1/" + VelocityForwarding.SECRET_FILE), hostFile);

        assertThrows(IOException.class, () -> VelocityForwarding.forwardingSecret(List.of(GAME, PROXY), directories));
    }
}
