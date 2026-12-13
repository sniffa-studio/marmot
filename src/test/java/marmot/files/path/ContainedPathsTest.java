package marmot.files.path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ContainedPathsTest {

    @Test
    void ordinaryPathsInsideTheDirectoryAreFine(@TempDir Path base) throws Exception {
        ContainedPaths.createDirectories(base, base.resolve("plugins/config"));
        ContainedPaths.writeString(base, base.resolve("plugins/config/a.yml"), "x: 1");

        assertTrue(ContainedPaths.isRegularFile(base, base.resolve("plugins/config/a.yml")));
        assertEquals("x: 1", ContainedPaths.readString(base, base.resolve("plugins/config/a.yml"), 100));
    }

    @Test
    void aSymlinkedDirectoryOnTheWayIsRefused(@TempDir Path base, @TempDir Path host) throws Exception {
        Files.createSymbolicLink(base.resolve("plugins"), host);

        assertThrows(IOException.class, () -> ContainedPaths.writeString(base, base.resolve("plugins/evil.jar"), "x"));
        assertThrows(IOException.class, () -> ContainedPaths.createDirectories(base, base.resolve("plugins/deeper")));
        assertFalse(Files.exists(host.resolve("evil.jar")));
        assertFalse(Files.exists(host.resolve("deeper")));
    }

    @Test
    void aSymlinkedFileIsNeitherReadNorWritten(@TempDir Path base, @TempDir Path host) throws Exception {
        Path secret = Files.writeString(host.resolve("shadow"), "root:secret");
        Files.createSymbolicLink(base.resolve("ops.json"), secret);

        assertThrows(IOException.class, () -> ContainedPaths.read(base, base.resolve("ops.json"), 100));
        assertThrows(IOException.class, () -> ContainedPaths.writeString(base, base.resolve("ops.json"), "[]"));
        assertThrows(IOException.class, () -> ContainedPaths.isRegularFile(base, base.resolve("ops.json")));
        assertEquals("root:secret", Files.readString(secret));
    }

    @Test
    void pathsOutsideTheDirectoryAreRefused(@TempDir Path base) {
        assertThrows(IOException.class, () -> ContainedPaths.checked(base, base.resolve("../elsewhere")));
        assertThrows(IOException.class, () -> ContainedPaths.checked(base, base));
    }

    @Test
    void oversizedFilesAreNotRead(@TempDir Path base) throws Exception {
        Files.writeString(base.resolve("big.json"), "x".repeat(200));

        assertThrows(IOException.class, () -> ContainedPaths.read(base, base.resolve("big.json"), 100));
    }
}
