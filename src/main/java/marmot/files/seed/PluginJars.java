package marmot.files.seed;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

public final class PluginJars {

    private static final List<String> DESCRIPTORS = List.of("paper-plugin.yml", "plugin.yml");

    private PluginJars() {}

    public static Optional<String> name(Path jar) {
        try (ZipFile zip = new ZipFile(jar.toFile())) {
            for (String descriptor : DESCRIPTORS) {
                ZipEntry entry = zip.getEntry(descriptor);
                if (entry == null) {
                    continue;
                }
                try (BufferedReader reader =
                        new BufferedReader(new InputStreamReader(zip.getInputStream(entry), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        if (line.startsWith("name:")) {
                            String value = line.substring("name:".length())
                                    .trim()
                                    .replace("\"", "")
                                    .replace("'", "");
                            return value.isEmpty() ? Optional.empty() : Optional.of(value);
                        }
                    }
                }
            }
        } catch (IOException e) {
            return Optional.empty();
        }
        return Optional.empty();
    }

    public static List<Path> jarsIn(Path directory) throws IOException {
        if (!Files.isDirectory(directory)) {
            return List.of();
        }
        try (Stream<Path> entries = Files.list(directory)) {
            return entries.filter(path -> path.getFileName().toString().endsWith(".jar"))
                    .filter(Files::isRegularFile)
                    .sorted()
                    .toList();
        }
    }
}
