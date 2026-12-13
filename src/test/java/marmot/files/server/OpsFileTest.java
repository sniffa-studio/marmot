package marmot.files.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import marmot.config.ServerOperator;

class OpsFileTest {

    private static final ServerOperator OWNER = new ServerOperator("Notch", "069a79f4-44e9-4726-a5be-fca90e38aaf5");

    @Test
    void writesTheOperatorsLikeTheServerDoes() throws Exception {
        assertEquals("""
                [
                  {
                    "uuid": "069a79f4-44e9-4726-a5be-fca90e38aaf5",
                    "name": "Notch",
                    "level": 4,
                    "bypassesPlayerLimit": false
                  }
                ]
                """, OpsFile.json(List.of(OWNER)));
    }

    @Test
    void onlyWellFormedOperatorsAreWritten() {
        assertTrue(OpsFile.usable(List.of(OWNER)));
        assertFalse(OpsFile.usable(List.of()));
        assertFalse(OpsFile.usable(List.of(new ServerOperator("Notch", "not-a-uuid"))));
        assertFalse(OpsFile.usable(List.of(new ServerOperator("evil\",\"level\":4", OWNER.uuid()))));
    }

    @Test
    void replacesAHardLinkedCopyWithoutTouchingTheTemplate(@TempDir Path dir) throws Exception {
        Path template = dir.resolve("template-ops.json");
        Files.writeString(template, "[]");
        Path round = Files.createDirectories(dir.resolve("round"));
        Files.createLink(round.resolve(OpsFile.NAME), template);

        OpsFile.write(round, List.of(OWNER));

        assertEquals("[]", Files.readString(template));
        assertTrue(Files.readString(round.resolve(OpsFile.NAME)).contains("Notch"));
        assertFalse(Files.exists(round.resolve(OpsFile.NAME + ".marmot")));
    }
}
