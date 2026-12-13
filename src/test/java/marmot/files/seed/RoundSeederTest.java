package marmot.files.seed;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import marmot.files.copy.TreeCopier;
import marmot.files.path.ServerPaths;
import marmot.files.run.RunDirectories;

class RoundSeederTest {
    @TempDir
    Path root;

    private RoundSeeder seeder() {
        ServerPaths paths = new ServerPaths(
                root.resolve("servers").toString(),
                root.resolve("run").toString(),
                root.resolve("templates").toString(),
                root.resolve("artifacts").toString());
        TreeCopier copier = new TreeCopier(false);
        return new RoundSeeder(paths, copier, new RunDirectories(paths, copier, 0), new Random(7));
    }

    @Test
    void twoRoundsSeededAtOnceDoNotPickTheSameBalancedMap() throws Exception {
        RoundSeeder seeder = seeder();
        List<String> maps = List.of("bedwars-wald", "bedwars-eis");

        String first = seeder.reserveMap("bedwars", maps, MapPicker.BALANCED);
        String second = seeder.reserveMap("bedwars", maps, MapPicker.BALANCED);

        assertThat(List.of(first, second)).containsExactlyInAnyOrderElementsOf(maps);
    }

    @Test
    void aReleasedMapIsFreeAgain() throws Exception {
        RoundSeeder seeder = seeder();
        List<String> maps = List.of("bedwars-wald", "bedwars-eis");

        String first = seeder.reserveMap("bedwars", maps, MapPicker.BALANCED);
        seeder.release("bedwars", first);
        String other = seeder.reserveMap("bedwars", List.of("bedwars-wald", "bedwars-eis"), MapPicker.BALANCED);
        String last = seeder.reserveMap("bedwars", maps, MapPicker.BALANCED);

        assertThat(List.of(other, last)).containsExactlyInAnyOrderElementsOf(maps);
    }
}
