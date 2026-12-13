package marmot.local;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class NodeSecretTest {

    @Test
    void isCreatedOnceReadableOnlyByItsOwnerAndThenReused(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("state/secret");

        byte[] first = NodeSecret.loadOrCreate(file);
        byte[] second = NodeSecret.loadOrCreate(file);

        assertThat(first).hasSize(32).isEqualTo(second);
        assertThat(PosixFilePermissions.toString(Files.getPosixFilePermissions(file))).isEqualTo("rw-------");
    }
}
