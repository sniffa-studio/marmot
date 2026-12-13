package marmot.adapter.docker.run;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ContainerUserTest {
    @Test
    void chownsASinglePathToTheContainerUser() {
        assertEquals(
                List.of("chown", "-h", "1000:1000", "/srv/file"), ContainerUser.command(Path.of("/srv/file"), false));
    }

    @Test
    void chownsADirectoryTreeToTheContainerUser() {
        assertEquals(List.of("chown", "-R", "1000:1000", "/srv/dir"), ContainerUser.command(Path.of("/srv/dir"), true));
    }

    @Test
    void reportsAFailedChownInsteadOfThrowing(@TempDir Path dir) throws Exception {
        assertFalse(ContainerUser.chown(dir.resolve("missing"), Duration.ofSeconds(10)));
    }
}
