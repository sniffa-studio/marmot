package marmot.files.path;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;
import java.util.stream.Stream;

public final class PathGuard {
    public static final String FORBIDDEN_ROOTS_PROPERTY = "marmot.forbiddenRoots";

    private static final Pattern SAFE_NAME = Pattern.compile("[a-zA-Z0-9][a-zA-Z0-9_.-]{0,63}");

    private PathGuard() {}

    public static Path guarded(Path path) {
        String forbidden = System.getProperty(FORBIDDEN_ROOTS_PROPERTY, "");
        if (forbidden.isBlank()) {
            return path;
        }
        Path resolved = path.toAbsolutePath().normalize();
        for (String root : forbidden.split(",", -1)) {
            if (!root.isBlank() && resolved.startsWith(Path.of(root.strip()))) {
                throw new IllegalStateException(
                        "refusing to touch " + path + " - " + root.strip() + " is off limits in this JVM");
            }
        }
        return path;
    }

    public static String requireSafe(String name, String what) {
        if (name == null || !SAFE_NAME.matcher(name).matches()) {
            throw new IllegalArgumentException(what + " is not usable in a path: " + name);
        }
        return name;
    }

    public static boolean safe(String name) {
        return SAFE_NAME.matcher(name).matches();
    }

    public static boolean hasFiles(Path directory) {
        if (!Files.isDirectory(directory)) {
            return false;
        }
        try (Stream<Path> entries = Files.list(directory)) {
            return entries.findAny().isPresent();
        } catch (IOException e) {
            return false;
        }
    }
}
