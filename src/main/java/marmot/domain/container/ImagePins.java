package marmot.domain.container;

import java.util.LinkedHashMap;
import java.util.Map;

public record ImagePins(Map<String, String> tags) {
    public static final ImagePins NONE = new ImagePins(Map.of());

    public static final ImagePins DEFAULT = new ImagePins(Map.of(
            "itzg/minecraft-server", "2026.10.0-java25",
            "itzg/mc-proxy", "2026.10.1-java25"));

    public ImagePins {
        tags = Map.copyOf(tags);
    }

    public static ImagePins parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return DEFAULT;
        }
        if (raw.trim().equalsIgnoreCase("off")) {
            return NONE;
        }
        Map<String, String> tags = new LinkedHashMap<>();
        for (String entry : raw.split(",")) {
            int split = entry.lastIndexOf('=');
            if (split > 0 && split < entry.length() - 1) {
                tags.put(
                        entry.substring(0, split).trim(),
                        entry.substring(split + 1).trim());
            }
        }
        return new ImagePins(tags);
    }

    public String resolve(String image) {
        if (image == null
                || image.isBlank()
                || image.contains("@")
                || image.lastIndexOf(':') > image.lastIndexOf('/')) {
            return image;
        }
        String tag = tags.get(image);
        return tag == null ? image : image + ":" + tag;
    }
}
