package marmot.files.directory;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import marmot.domain.container.ContainerSpec;
import marmot.files.copy.TreeCopier;
import marmot.files.seed.MapPicker;

class ServerDirectoriesTest {
    private final ServerDirectories production = new ServerDirectories(
            ServerDirectories.DEFAULT_STATIC_ROOT,
            ServerDirectories.DEFAULT_RUN_ROOT,
            ServerDirectories.DEFAULT_TEMPLATE_ROOT);

    @Test
    void staticServersKeepTheExactPathTheyAlwaysHad() {
        assertEquals("/var/lib/marmot/servers/lobby-1", production.dataDir("lobby-1", ""));
        assertEquals("/var/lib/marmot/servers/lobby-1", production.dataDir("lobby-1", null));
        assertEquals("/var/lib/marmot/servers/gameshow-1", production.dataDir("gameshow-1", "   "));
    }

    @Test
    void theFingerprintOfAKnownStaticSpecHasNotMoved() {
        ContainerSpec spec = new ContainerSpec(
                "lobby-1",
                "itzg/minecraft-server",
                25565,
                25565,
                26565,
                "secret",
                "PAPER",
                "1.21.11",
                false,
                production.dataDir("lobby-1", ""),
                4096,
                Map.of());

        assertEquals("66fb7cb5b5f74ff1", spec.fingerprint());
    }

    @Test
    void dynamicServersLiveOutsideTheBackedUpRoot() {
        String dir = production.dataDir("bedwars-1", "bedwars");

        assertEquals("/var/lib/marmot/run/bedwars-1", dir);
        assertFalse(
                dir.startsWith(production.staticRoot() + "/"),
                "round data must not sit under the directory the nightly backup archives");
    }

    @Test
    void isDynamicTreatsBlankAsStatic() {
        assertFalse(ServerDirectories.isDynamic(null));
        assertFalse(ServerDirectories.isDynamic(""));
        assertFalse(ServerDirectories.isDynamic("  "));
        assertTrue(ServerDirectories.isDynamic("bedwars"));
    }

    @Test
    void namesThatWouldEscapeTheRootAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> production.dataDir("../../etc", "bedwars"));
        assertThrows(IllegalArgumentException.class, () -> production.dataDir("lobby-1/../..", ""));
        assertThrows(IllegalArgumentException.class, () -> production.templatePath("../secrets"));
        assertThrows(IllegalArgumentException.class, () -> production.templatePath("bed/wars"));
        assertThrows(IllegalArgumentException.class, () -> production.dataDir(null, ""));
        assertThrows(IllegalArgumentException.class, () -> production.discardRunDirectory("../.."));
    }

    @Test
    void testsCannotTouchTheProductionRoots() {
        assertThrows(IllegalStateException.class, () -> production.dataPath("lobby-1", ""));
        assertThrows(IllegalStateException.class, () -> production.dataPath("bedwars-1", "bedwars"));
        assertThrows(IllegalStateException.class, () -> production.templatePath("bedwars"));
        assertThrows(IllegalStateException.class, () -> production.orphans(Set.of()));
        assertThrows(IllegalStateException.class, () -> production.discardRunDirectory("bedwars-1"));
        assertThrows(IllegalStateException.class, () -> production.prepare("bedwars-1", "bedwars", false));
        assertThrows(IllegalStateException.class, production::availableTemplates);
    }

    @Test
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = "seeding shells out to cp -a; CI runs Linux")
    void aDynamicServerIsSeededFromItsTemplate(@TempDir Path root) throws Exception {
        Fixture fixture = new Fixture(root);
        fixture.template("bedwars", "plugins/Arena.jar", "a jar");
        fixture.template("bedwars", "world/level.dat", "a world");

        fixture.directories.prepare("bedwars-1", "bedwars", false);

        assertEquals("a jar", fixture.read("run/bedwars-1/plugins/Arena.jar"));
        assertEquals("a world", fixture.read("run/bedwars-1/world/level.dat"));
    }

    @Test
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = "seeding shells out to cp -a; CI runs Linux")
    void layersComeFirstAndTheTemplateWinsOnTheSameFile(@TempDir Path root) throws Exception {
        Fixture fixture = new Fixture(root);
        fixture.template("paper-base", "plugins/paper-common.jar", "shared plugin");
        fixture.template("paper-base", "plugins/paper-common/config.yml", "base config");
        fixture.template("nexo-base", "plugins/Nexo.jar", "nexo");
        fixture.template("bedwars", "plugins/paper-common/config.yml", "bedwars config");
        fixture.template("bedwars", "world/level.dat", "a world");

        fixture.directories.prepare("bedwars-1", "bedwars", List.of("paper-base", "nexo-base"), false);

        assertEquals("shared plugin", fixture.read("run/bedwars-1/plugins/paper-common.jar"));
        assertEquals("nexo", fixture.read("run/bedwars-1/plugins/Nexo.jar"));
        assertEquals("bedwars config", fixture.read("run/bedwars-1/plugins/paper-common/config.yml"));
        assertEquals("a world", fixture.read("run/bedwars-1/world/level.dat"));
    }

    @Test
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = "seeding shells out to cp -a; CI runs Linux")
    void jarsAreSharedWithTheTemplateButWorldsAreCopied(@TempDir Path root) throws Exception {
        Fixture fixture = new Fixture(root);
        fixture.template("paper-base", "plugins/Nexo.jar", "nexo");
        fixture.template("bedwars", "plugins/Arena.jar", "a jar");
        fixture.template("bedwars", "world/level.dat", "a world");

        fixture.directories.prepare("bedwars-1", "bedwars", List.of("paper-base"), false);

        assertTrue(Files.isSameFile(
                root.resolve("templates/bedwars/plugins/Arena.jar"), root.resolve("run/bedwars-1/plugins/Arena.jar")));
        assertTrue(Files.isSameFile(
                root.resolve("templates/paper-base/plugins/Nexo.jar"), root.resolve("run/bedwars-1/plugins/Nexo.jar")));
        assertFalse(Files.isSameFile(
                root.resolve("templates/bedwars/world/level.dat"), root.resolve("run/bedwars-1/world/level.dat")));

        fixture.write("run/bedwars-1/world/level.dat", "changed by the round");
        assertEquals("a world", fixture.read("templates/bedwars/world/level.dat"));
    }

    @Test
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = "seeding shells out to cp -a; CI runs Linux")
    void linkingCanBeSwitchedOff(@TempDir Path root) throws Exception {
        ServerDirectories copying = new ServerDirectories(
                root.resolve("servers").toString(),
                root.resolve("run").toString(),
                root.resolve("templates").toString(),
                false);
        Fixture fixture = new Fixture(root);
        fixture.template("bedwars", "plugins/Arena.jar", "a jar");

        copying.prepare("bedwars-1", "bedwars", false);

        assertEquals("a jar", fixture.read("run/bedwars-1/plugins/Arena.jar"));
        assertFalse(Files.isSameFile(
                root.resolve("templates/bedwars/plugins/Arena.jar"), root.resolve("run/bedwars-1/plugins/Arena.jar")));
    }

    @Test
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = "seeding shells out to cp -a; CI runs Linux")
    void aMissingLayerStopsTheRoundFromStartingHalfBuilt(@TempDir Path root) throws Exception {
        Fixture fixture = new Fixture(root);
        fixture.template("bedwars", "world/level.dat", "a world");

        IOException missing = assertThrows(
                IOException.class,
                () -> fixture.directories.prepare("bedwars-1", "bedwars", List.of("paper-base"), false));

        assertTrue(missing.getMessage().contains("paper-base"));
        assertFalse(Files.exists(root.resolve("run/bedwars-1")));
    }

    @Test
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = "seeding shells out to cp -a; CI runs Linux")
    void aRoundGetsAMapLaidOverItsTemplate(@TempDir Path root) throws Exception {
        Fixture fixture = new Fixture(root);
        fixture.template("bedwars", "world/level.dat", "the template world");
        fixture.template("bedwars", "plugins/Arena.jar", "a jar");
        fixture.template("bedwars-wald", "world/level.dat", "the forest");

        fixture.directories.prepare("bedwars-1", "bedwars", List.of(), List.of("bedwars-wald"), "random", false);

        assertEquals("the forest", fixture.read("run/bedwars-1/world/level.dat"));
        assertEquals("a jar", fixture.read("run/bedwars-1/plugins/Arena.jar"));
        assertEquals("bedwars-wald", fixture.read("run/bedwars-1/" + ServerDirectories.MAP_MARKER));
    }

    @Test
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = "seeding shells out to cp -a; CI runs Linux")
    void balancedMapsGoToTheOneNobodyPlays(@TempDir Path root) throws Exception {
        Fixture fixture = new Fixture(root);
        fixture.template("bedwars", "server.properties", "motd=x");
        fixture.template("bedwars-wald", "world/level.dat", "the forest");
        fixture.template("bedwars-eis", "world/level.dat", "the ice");
        List<String> maps = List.of("bedwars-wald", "bedwars-eis");

        fixture.directories.prepare("bedwars-1", "bedwars", List.of(), maps, MapPicker.BALANCED, false);
        String first = fixture.read("run/bedwars-1/" + ServerDirectories.MAP_MARKER);
        fixture.directories.prepare("bedwars-2", "bedwars", List.of(), maps, MapPicker.BALANCED, false);
        String second = fixture.read("run/bedwars-2/" + ServerDirectories.MAP_MARKER);

        assertTrue(maps.contains(first));
        assertTrue(maps.contains(second));
        assertFalse(first.equals(second));
        assertEquals(Map.of("bedwars-wald", 1, "bedwars-eis", 1), fixture.directories.mapsInUse("bedwars"));
    }

    @Test
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = "seeding shells out to cp -a; CI runs Linux")
    void aMapWithoutFilesStopsTheRound(@TempDir Path root) throws Exception {
        Fixture fixture = new Fixture(root);
        fixture.template("bedwars", "world/level.dat", "a world");

        IOException missing = assertThrows(
                IOException.class,
                () -> fixture.directories.prepare(
                        "bedwars-1", "bedwars", List.of(), List.of("bedwars-wald"), "random", false));

        assertTrue(missing.getMessage().contains("bedwars-wald"));
        assertFalse(Files.exists(root.resolve("run/bedwars-1")));
    }

    @Test
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = "seeding shells out to cp -a; CI runs Linux")
    void seedingLeavesAnExistingDirectoryAlone(@TempDir Path root) throws Exception {
        Fixture fixture = new Fixture(root);
        fixture.template("bedwars", "world/level.dat", "the pristine template");
        fixture.directories.prepare("bedwars-1", "bedwars", false);
        fixture.write("run/bedwars-1/world/level.dat", "a round in progress");

        fixture.directories.prepare("bedwars-1", "bedwars", false);

        assertEquals(
                "a round in progress",
                fixture.read("run/bedwars-1/world/level.dat"),
                "a rebuilt container must not roll its own round back to the template");
    }

    @Test
    void seedingAStaticServerDoesNothingAtAll(@TempDir Path root) throws Exception {
        Fixture fixture = new Fixture(root);

        fixture.directories.prepare("lobby-1", "", false);

        assertFalse(Files.exists(root.resolve("run")), "a static server has no run directory");
    }

    @Test
    void aTemplateWithoutFilesStartsWithAFreshWorld(@TempDir Path root) throws Exception {
        Fixture fixture = new Fixture(root);
        Files.createDirectories(root.resolve("templates/skywars"));

        fixture.directories.prepare("bedwars-1", "does-not-exist", false);
        fixture.directories.prepare("skywars-1", "skywars", false);

        for (String server : List.of("run/bedwars-1", "run/skywars-1")) {
            assertTrue(Files.isDirectory(root.resolve(server)), server);
            try (var entries = Files.list(root.resolve(server))) {
                assertFalse(entries.findAny().isPresent(), server + " should start empty");
            }
        }
    }

    @Test
    void aServerThatBringsItsOwnJarStillNeedsTheFiles(@TempDir Path root) throws Exception {
        Fixture fixture = new Fixture(root);
        Files.createDirectories(root.resolve("templates/arena"));

        IOException missing =
                assertThrows(IOException.class, () -> fixture.directories.prepare("race-1", "does-not-exist", true));
        assertThrows(IOException.class, () -> fixture.directories.prepare("arena-1", "arena", true));

        assertTrue(missing.getMessage().contains("does-not-exist"));
        assertFalse(Files.exists(root.resolve("run/race-1")));
        assertFalse(Files.exists(root.resolve("run/arena-1")));
    }

    @Test
    void onlyFilledTemplatesAreReportedAndUploadsInProgressAreNot(@TempDir Path root) throws Exception {
        Fixture fixture = new Fixture(root);
        assertEquals(List.of(), fixture.directories.availableTemplates());

        fixture.template("oneblockrace", "plugins/race.jar", "jar");
        fixture.template("bedwars", "server.properties", "x");
        fixture.write("templates/.skywars-upload/plugins/a.jar", "jar");
        Files.createDirectories(root.resolve("templates/empty"));

        assertEquals(List.of("bedwars", "oneblockrace"), fixture.directories.availableTemplates());
    }

    @Test
    void stoppingADynamicServerDiscardsItsDirectory(@TempDir Path root) throws Exception {
        Fixture fixture = new Fixture(root);
        fixture.write("run/bedwars-1/world/level.dat", "a finished round");

        fixture.directories.discard("bedwars-1", "bedwars");

        assertFalse(Files.exists(root.resolve("run/bedwars-1")));
    }

    @Test
    void stoppingAStaticServerLeavesItsWorldWhereItIs(@TempDir Path root) throws Exception {
        Fixture fixture = new Fixture(root);
        fixture.write("servers/lobby-1/world/level.dat", "years of building");

        fixture.directories.discard("lobby-1", "");

        assertEquals("years of building", fixture.read("servers/lobby-1/world/level.dat"));
    }

    @Test
    void discardingTwiceIsHarmless(@TempDir Path root) throws Exception {
        Fixture fixture = new Fixture(root);
        fixture.write("run/bedwars-1/world/level.dat", "a finished round");

        fixture.directories.discard("bedwars-1", "bedwars");
        fixture.directories.discard("bedwars-1", "bedwars");

        assertFalse(Files.exists(root.resolve("run/bedwars-1")));
    }

    @Test
    void orphansAreTheRunDirectoriesNobodyAskedFor(@TempDir Path root) throws Exception {
        Fixture fixture = new Fixture(root);
        fixture.write("run/bedwars-1/world/level.dat", "wanted");
        fixture.write("run/bedwars-2/world/level.dat", "left behind");
        fixture.write("run/bedwars-3.incoming/world/level.dat", "half copied");

        List<String> orphans = fixture.directories.orphans(Set.of("bedwars-1"));

        assertEquals(List.of("bedwars-2"), orphans, "a staging directory is mid-copy, not an orphan");
    }

    @Test
    void nothingUnderTheStaticRootIsEverAnOrphan(@TempDir Path root) throws Exception {
        Fixture fixture = new Fixture(root);
        fixture.write("servers/lobby-1/world/level.dat", "years of building");

        assertEquals(List.of(), fixture.directories.orphans(Set.of()));
    }

    @Test
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = "seeding shells out to cp -a; CI runs Linux")
    void aCopyThatPrintsALotDoesNotBlockOnItsOwnOutput(@TempDir Path root) throws Exception {
        Path source = Files.createDirectories(root.resolve("source"));
        Path destination = Files.createDirectories(root.resolve("destination"));

        TreeCopier.CopyResult result = assertTimeoutPreemptively(
                Duration.ofSeconds(20),
                () -> TreeCopier.runCp(
                        source,
                        destination,
                        Duration.ofMinutes(5),
                        "sh",
                        "-c",
                        "i=0; while [ $i -lt 20000 ]; do echo \"cp: cannot create regular file $i: No space left on device\"; "
                                + "i=$((i+1)); done; echo last line; exit 1",
                        "cp"));

        assertFalse(result.ok());
        assertTrue(result.output().endsWith("last line"), result.output());
        assertTrue(result.output().length() <= 4096, "only the tail of the output is kept");
    }

    @Test
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = "seeding shells out to cp -a; CI runs Linux")
    void seedingFailsFastWhenTheDiskIsTooFull(@TempDir Path root) throws Exception {
        Fixture fixture = new Fixture(root);
        fixture.template("bedwars", "world/level.dat", "a world");
        ServerDirectories full = new ServerDirectories(
                root.resolve("servers").toString(),
                root.resolve("run").toString(),
                root.resolve("templates").toString(),
                true,
                root.resolve("artifacts").toString(),
                Long.MAX_VALUE);

        IOException error = assertThrows(IOException.class, () -> full.prepare("bedwars-1", "bedwars", false));

        assertTrue(error.getMessage().contains("not enough disk space"), error.getMessage());
        assertFalse(Files.exists(root.resolve("run/bedwars-1")));
        assertFalse(Files.exists(root.resolve("run/bedwars-1.incoming")));
    }

    @Test
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = "seeding shells out to cp -a; CI runs Linux")
    void layingLayersOverAStaticServerAlsoChecksTheDisk(@TempDir Path root) throws Exception {
        Fixture fixture = new Fixture(root);
        fixture.template("paper-base", "plugins/paper-common/config.yml", "base config");
        ServerDirectories full = new ServerDirectories(
                root.resolve("servers").toString(),
                root.resolve("run").toString(),
                root.resolve("templates").toString(),
                true,
                root.resolve("artifacts").toString(),
                Long.MAX_VALUE);

        assertThrows(IOException.class, () -> full.prepare("lobby-1", "", List.of("paper-base"), false));
        assertFalse(Files.exists(root.resolve("servers/lobby-1/plugins")));
    }

    private static final class Fixture {
        private final Path root;
        private final ServerDirectories directories;

        Fixture(Path root) {
            this.root = root;
            this.directories = new ServerDirectories(
                    root.resolve("servers").toString(),
                    root.resolve("run").toString(),
                    root.resolve("templates").toString());
        }

        void template(String name, String relativePath, String content) throws IOException {
            write("templates/" + name + "/" + relativePath, content);
        }

        void write(String relativePath, String content) throws IOException {
            Path file = root.resolve(relativePath);
            Files.createDirectories(file.getParent());
            Files.writeString(file, content);
        }

        String read(String relativePath) throws IOException {
            return Files.readString(root.resolve(relativePath));
        }
    }
}
