package marmot.files;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import marmot.files.directory.ServerDirectories;

class ArtifactInclusionTest {

    private static ServerDirectories directories(Path root) {
        return new ServerDirectories(
                root.resolve("servers").toString(),
                root.resolve("run").toString(),
                root.resolve("templates").toString(),
                true,
                root.resolve("artifacts").toString());
    }

    private static void plugin(Path jar, String name, String filler) throws IOException {
        Files.createDirectories(jar.getParent());
        try (OutputStream out = Files.newOutputStream(jar);
                ZipOutputStream zip = new ZipOutputStream(out)) {
            zip.putNextEntry(new ZipEntry("plugin.yml"));
            zip.write(("name: " + name + "\nversion: 1\n").getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
            zip.putNextEntry(new ZipEntry("filler.txt"));
            zip.write(filler.getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }
    }

    private static List<String> plugins(Path root) throws IOException {
        try (var files = Files.list(root.resolve("run/race-1/plugins"))) {
            return files.map(path -> path.getFileName().toString()).sorted().toList();
        }
    }

    @Test
    void theNewestJarReplacesTheOneFromTheTemplate(@TempDir Path root) throws Exception {
        plugin(root.resolve("run/race-1/plugins/oneblockrace-old.jar"), "OneBlockRace", "old");
        plugin(root.resolve("run/race-1/plugins/other.jar"), "Other", "x");
        plugin(root.resolve("artifacts/oneblockrace/oneblockrace-1.0.0.jar"), "OneBlockRace", "new");

        directories(root).includeArtifacts("race-1", "race", List.of("oneblockrace"));

        assertEquals(List.of("oneblockrace-1.0.0.jar", "other.jar"), plugins(root));
    }

    @Test
    void aJarWithoutPluginYmlIsLeftOut(@TempDir Path root) throws Exception {
        Path broken = root.resolve("artifacts/oneblockrace/half-copied.jar");
        Files.createDirectories(broken.getParent());
        Files.writeString(broken, "not a zip yet");
        plugin(root.resolve("run/race-1/plugins/oneblockrace-old.jar"), "OneBlockRace", "old");

        directories(root).includeArtifacts("race-1", "race", List.of("oneblockrace"));

        assertEquals(List.of("oneblockrace-old.jar"), plugins(root));
    }

    @Test
    void theShadedJarWinsOverThePlainOne(@TempDir Path root) throws Exception {
        Files.createDirectories(root.resolve("run/race-1"));
        plugin(
                root.resolve("artifacts/oneblockrace/race-1.0.0-all.jar"),
                "OneBlockRace",
                "a lot of shaded classes ".repeat(200));
        plugin(root.resolve("artifacts/oneblockrace/race-1.0.0.jar"), "OneBlockRace", "thin");

        directories(root).includeArtifacts("race-1", "race", List.of("oneblockrace"));

        assertEquals(List.of("race-1.0.0-all.jar"), plugins(root));
    }

    @Test
    void aStaticServerIsNotTouched(@TempDir Path root) throws Exception {
        plugin(root.resolve("artifacts/newlobby/lobby.jar"), "Lobby", "x");

        directories(root).includeArtifacts("lobby-1", "", List.of("newlobby"));

        assertFalse(Files.exists(root.resolve("servers/lobby-1/plugins")));
    }

    @Test
    void anArtifactNameCannotLeaveTheArtifactRoot(@TempDir Path root) throws Exception {
        Files.createDirectories(root.resolve("run/race-1"));
        assertThrows(
                IllegalArgumentException.class,
                () -> directories(root).includeArtifacts("race-1", "race", List.of("../templates")));
    }
}
