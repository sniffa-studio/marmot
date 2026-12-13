package marmot.files.server;

import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import marmot.adapter.docker.run.ContainerUser;

public final class ServerCache {
    public static final Path DEFAULT_ROOT = Path.of("/var/lib/marmot/cache/server");

    static final List<String> FOLDERS = List.of("libraries", "versions", "cache");

    private static final Logger LOGGER = LoggerFactory.getLogger(ServerCache.class);
    private static final Pattern SAFE_VERSION = Pattern.compile("[A-Za-z0-9._-]{1,40}");
    private static final Pattern PAPER_BUILD = Pattern.compile("paper-(\\d+\\.\\d+(?:\\.\\d+)?)-(\\d+)\\.jar");
    private static final String LINKED_FOLDER = "libraries";
    private static final Duration CHOWN_TIMEOUT = Duration.ofSeconds(30);

    private final Path root;

    public ServerCache(Path root) {
        this.root = root;
    }

    public static Optional<String> key(String serverType, String version) {
        if (serverType == null
                || !"PAPER".equals(serverType.toUpperCase(Locale.ROOT))
                || version == null
                || !SAFE_VERSION.matcher(version).matches()) {
            return Optional.empty();
        }
        return Optional.of("paper-" + version.toLowerCase(Locale.ROOT));
    }

    public static Optional<String> key(String serverType, String version, String paperJar) {
        Optional<String> byVersion = key(serverType, version);
        if (byVersion.isEmpty() || paperJar == null || paperJar.isBlank()) {
            return byVersion;
        }
        Path fileName = Path.of(paperJar).getFileName();
        Matcher build = PAPER_BUILD.matcher(fileName == null ? "" : fileName.toString());
        if (!build.matches()) {
            return byVersion;
        }
        return Optional.of("paper-" + build.group(1) + "-" + build.group(2));
    }

    public int seed(String key, Path dataDir) throws IOException, InterruptedException {
        Path source = root.resolve(key);
        int added = 0;
        for (String folder : FOLDERS) {
            Path from = source.resolve(folder);
            if (Files.isDirectory(from)) {
                Path to = dataDir.resolve(folder);
                added += merge(from, to, LINKED_FOLDER.equals(folder));
                ContainerUser.chownRecursively(to, CHOWN_TIMEOUT);
            }
        }
        return added;
    }

    public int capture(String key, Path dataDir) throws IOException {
        Path target = root.resolve(key);
        int added = 0;
        for (String folder : FOLDERS) {
            Path from = dataDir.resolve(folder);
            if (Files.isDirectory(from)) {
                added += merge(from, target.resolve(folder), false);
            }
        }
        return added;
    }

    static int merge(Path from, Path to, boolean linkLibraries) throws IOException {
        int added = 0;
        try (Stream<Path> files = Files.walk(from)) {
            for (Path file : (Iterable<Path>) files::iterator) {
                Path destination = to.resolve(from.relativize(file).toString());
                if (Files.isDirectory(file)) {
                    Files.createDirectories(destination);
                } else if (Files.isRegularFile(file)
                        && !file.getFileName().toString().endsWith(".tmp")
                        && Files.notExists(destination)) {
                    boolean link = linkLibraries && versionNamed(from.relativize(file));
                    if (place(file, destination, link)) {
                        added++;
                    }
                }
            }
        }
        return added;
    }

    static boolean versionNamed(Path library) {
        int depth = library.getNameCount();
        if (depth < 3) {
            return false;
        }
        String fileName = library.getFileName().toString();
        String version = library.getName(depth - 2).toString();
        String artifact = library.getName(depth - 3).toString();
        return fileName.endsWith(".jar") && fileName.startsWith(artifact + "-" + version);
    }

    private static boolean place(Path file, Path destination, boolean link) throws IOException {
        if (link) {
            try {
                Files.createLink(destination, file);
                return true;
            } catch (FileAlreadyExistsException e) {
                return false;
            } catch (IOException | UnsupportedOperationException e) {
                LOGGER.debug("could not link {} into {}, copying it", file, destination, e);
            }
        }
        Path temp = destination.resolveSibling(destination.getFileName() + ".marmot-copy");
        try {
            Files.copy(file, temp, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.COPY_ATTRIBUTES);
            Files.move(temp, destination, StandardCopyOption.ATOMIC_MOVE);
            return true;
        } catch (FileAlreadyExistsException raced) {
            Files.deleteIfExists(temp);
            return false;
        } catch (IOException copyFailed) {
            Files.deleteIfExists(temp);
            LOGGER.debug("could not place {} in {}", file, destination, copyFailed);
            return false;
        }
    }
}
