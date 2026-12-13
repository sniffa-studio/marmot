package marmot.files;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import marmot.files.directory.ServerDirectories;
import marmot.files.seed.PluginJars;

class StaticLayersTest {

    @TempDir
    Path root;

    private ServerDirectories directories() {
        return new ServerDirectories(
                root.resolve("servers").toString(),
                root.resolve("run").toString(),
                root.resolve("templates").toString());
    }

    @Test
    void aLayerIsLaidOverAStaticServerAndKeepsItsOwnFiles() throws Exception {
        write("servers/lobby-1/world/level.dat", "years of building");
        write("servers/lobby-1/plugins/Nexo/settings.yml", "send_on_join: true");
        jar("servers/lobby-1/plugins/Nexo-1.25.jar", "Nexo");
        jar("servers/lobby-1/plugins/newlobby.jar", "NewLobby");
        jar("templates/paper-base/plugins/Nexo-1.26.jar", "Nexo");
        jar("templates/paper-base/plugins/paper-common.jar", "PaperCommon");
        write("templates/paper-base/plugins/Nexo/items/menu.yml", "items");

        directories().prepare("lobby-1", "", List.of("paper-base"), false);

        assertEquals("years of building", read("servers/lobby-1/world/level.dat"));
        assertEquals("send_on_join: true", read("servers/lobby-1/plugins/Nexo/settings.yml"));
        assertEquals("items", read("servers/lobby-1/plugins/Nexo/items/menu.yml"));
        assertTrue(Files.exists(root.resolve("servers/lobby-1/plugins/Nexo-1.26.jar")));
        assertTrue(Files.exists(root.resolve("servers/lobby-1/plugins/paper-common.jar")));
        assertTrue(Files.exists(root.resolve("servers/lobby-1/plugins/newlobby.jar")));
        assertFalse(
                Files.exists(root.resolve("servers/lobby-1/plugins/Nexo-1.25.jar")),
                "two Nexo jars would fight over the same plugin name");
        assertFalse(Files.exists(root.resolve("run/lobby-1.layers")));
    }

    @Test
    void aLayerFileWinsOverTheServersCopyOfIt() throws Exception {
        write("servers/lobby-1/plugins/Nexo/glyphs/icons.yml", "old icons");
        write("templates/paper-base/plugins/Nexo/glyphs/icons.yml", "new icons");

        directories().prepare("lobby-1", "", List.of("paper-base"), false);

        assertEquals("new icons", read("servers/lobby-1/plugins/Nexo/glyphs/icons.yml"));
    }

    @Test
    void aMissingLayerStopsTheStartAndTouchesNothing() throws Exception {
        write("servers/lobby-1/world/level.dat", "years of building");

        IOException missing = assertThrows(
                IOException.class, () -> directories().prepare("lobby-1", "", List.of("paper-base"), false));

        assertTrue(missing.getMessage().contains("Layer 'paper-base' of lobby-1 has no files"));
        assertEquals("years of building", read("servers/lobby-1/world/level.dat"));
    }

    @Test
    void aStaticServerWithoutLayersIsLeftAlone() throws Exception {
        directories().prepare("lobby-1", "", List.of(), false);

        assertFalse(Files.exists(root.resolve("servers/lobby-1")));
    }

    @Test
    void theLayerStagingFolderIsNoOrphan() throws Exception {
        Files.createDirectories(root.resolve("run/lobby-1.layers"));
        Files.createDirectories(root.resolve("run/race-1"));

        assertEquals(List.of("race-1"), directories().orphans(Set.of()));
    }

    @Test
    void readsThePluginNameFromEitherDescriptor() throws Exception {
        jar("a.jar", "Nexo");
        Path paper = root.resolve("b.jar");
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(paper))) {
            zip.putNextEntry(new ZipEntry("paper-plugin.yml"));
            zip.write("main: x.Y\nname: 'PaperCommon'\n".getBytes(StandardCharsets.UTF_8));
        }
        Files.writeString(root.resolve("c.jar"), "not a zip");

        assertEquals(Optional.of("Nexo"), PluginJars.name(root.resolve("a.jar")));
        assertEquals(Optional.of("PaperCommon"), PluginJars.name(paper));
        assertEquals(Optional.empty(), PluginJars.name(root.resolve("c.jar")));
    }

    private void jar(String relative, String pluginName) throws IOException {
        Path file = root.resolve(relative);
        Files.createDirectories(file.getParent());
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(file))) {
            zip.putNextEntry(new ZipEntry("plugin.yml"));
            zip.write(("name: " + pluginName + "\nversion: 1\nmain: x.Y\n").getBytes(StandardCharsets.UTF_8));
        }
    }

    private void write(String relative, String content) throws IOException {
        Path file = root.resolve(relative);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content);
    }

    private String read(String relative) throws IOException {
        return Files.readString(root.resolve(relative));
    }
}
