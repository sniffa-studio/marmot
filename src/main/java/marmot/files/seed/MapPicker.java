package marmot.files.seed;

import java.util.List;
import java.util.Map;
import java.util.random.RandomGenerator;

public final class MapPicker {

    public static final String BALANCED = "balanced";

    private MapPicker() {}

    public static String pick(List<String> maps, String mode, Map<String, Integer> inUse, RandomGenerator random) {
        List<String> choices = maps.stream()
                .filter(map -> map != null && !map.isBlank())
                .distinct()
                .toList();
        if (choices.isEmpty()) {
            return null;
        }
        if (BALANCED.equals(mode)) {
            int fewest = choices.stream()
                    .mapToInt(map -> inUse.getOrDefault(map, 0))
                    .min()
                    .orElse(0);
            choices = choices.stream()
                    .filter(map -> inUse.getOrDefault(map, 0) == fewest)
                    .toList();
        }
        return choices.get(random.nextInt(choices.size()));
    }
}
