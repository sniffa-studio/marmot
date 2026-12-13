package marmot.files.seed;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.Test;

class MapPickerTest {

    @Test
    void noMapsMeansNoPick() {
        assertNull(MapPicker.pick(List.of(), "random", Map.of(), new Random(1)));
        assertNull(MapPicker.pick(List.of(" "), "balanced", Map.of(), new Random(1)));
    }

    @Test
    void randomPicksOneOfTheMaps() {
        List<String> maps = List.of("obr-wald", "obr-wueste");
        for (int seed = 0; seed < 20; seed++) {
            assertTrue(maps.contains(MapPicker.pick(maps, "random", Map.of("obr-wald", 5), new Random(seed))));
        }
    }

    @Test
    void balancedPicksTheLeastPlayedMap() {
        List<String> maps = List.of("obr-wald", "obr-wueste", "obr-eis");
        Map<String, Integer> inUse = Map.of("obr-wald", 2, "obr-wueste", 1, "obr-eis", 3);
        for (int seed = 0; seed < 20; seed++) {
            assertEquals("obr-wueste", MapPicker.pick(maps, MapPicker.BALANCED, inUse, new Random(seed)));
        }
    }
}
