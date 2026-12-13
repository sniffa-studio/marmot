package marmot.paper;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class PaperJars {

    public interface Source {
        Build latest(String version) throws IOException, InterruptedException;

        void download(Build build, Path target) throws IOException, InterruptedException;
    }

    public record Build(String version, int id, String fileName, String url, String sha256) {}

    public static final Path DEFAULT_ROOT = Path.of("/var/lib/marmot/cache/paper");

    public static final String LATEST = "LATEST";

    static final Duration RECHECK = Duration.ofHours(1);

    static final int KEEP_PER_VERSION = 2;

    private static final Logger LOGGER = LoggerFactory.getLogger(PaperJars.class);

    private static final Pattern RELEASE = Pattern.compile("\\d+\\.\\d+(\\.\\d+)?");

    private static final Pattern JAR = Pattern.compile("paper-(\\d+\\.\\d+(?:\\.\\d+)?)-(\\d+)\\.jar");

    private record Resolved(String fileName, Instant checkedAt) {}

    private final Path root;
    private final Source source;
    private final Clock clock;
    private final Map<String, Resolved> resolved = new ConcurrentHashMap<>();
    private final Map<String, Object> versionLocks = new ConcurrentHashMap<>();
    private final Object diskLock = new Object();

    public PaperJars(Path root, Source source) {
        this(root, source, Clock.systemUTC());
    }

    PaperJars(Path root, Source source, Clock clock) {
        this.root = root;
        this.source = source;
        this.clock = clock;
    }

    public static boolean cacheable(String version) {
        String key = key(version);
        return LATEST.equals(key) || RELEASE.matcher(key).matches();
    }

    public static Optional<Path> aotCacheOf(Path jar) {
        Path cache = aotCachePath(jar);
        return Files.isRegularFile(cache) ? Optional.of(cache) : Optional.empty();
    }

    static Path aotCachePath(Path jar) {
        String name = jar.getFileName().toString();
        return jar.resolveSibling(name.substring(0, name.length() - ".jar".length()) + ".aot");
    }

    public Optional<Path> jarFor(String version) {
        if (!cacheable(version)) {
            return Optional.empty();
        }
        String key = key(version);
        synchronized (versionLocks.computeIfAbsent(key, ignored -> new Object())) {
            return resolve(key);
        }
    }

    private Optional<Path> resolve(String key) {
        Resolved known = resolved.get(key);
        if (known != null
                && present(known.fileName())
                && known.checkedAt().plus(RECHECK).isAfter(clock.instant())) {
            return Optional.of(root.resolve(known.fileName()));
        }
        try {
            Build build = source.latest(key);
            Matcher name = JAR.matcher(build.fileName());
            if (!name.matches()) {
                throw new IOException("PaperMC offered an unexpected file name: " + build.fileName());
            }
            synchronized (diskLock) {
                if (!present(build.fileName())) {
                    fetch(build);
                }
                resolved.put(key, new Resolved(build.fileName(), clock.instant()));
                prune(name.group(1));
            }
            return Optional.of(root.resolve(build.fileName()));
        } catch (IOException e) {
            Optional<Path> fallback = fallback(key, known);
            LOGGER.warn(
                    "could not get the latest Paper for {} ({}), {}",
                    key,
                    e.getMessage(),
                    fallback.map(path -> "using the cached " + path.getFileName())
                            .orElse("leaving the download to the server image"));
            return fallback;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return fallback(key, known);
        }
    }

    private Optional<Path> fallback(String key, Resolved known) {
        if (known != null && present(known.fileName())) {
            return Optional.of(root.resolve(known.fileName()));
        }
        return cached().stream()
                .filter(jar -> LATEST.equals(key) || jar.version().equals(key))
                .max(Comparator.comparing(CachedJar::version, PaperJars::compareVersions)
                        .thenComparingInt(CachedJar::build))
                .map(jar -> root.resolve(jar.fileName()));
    }

    private void fetch(Build build) throws IOException, InterruptedException {
        Files.createDirectories(root);
        Path part = root.resolve(build.fileName() + ".part");
        try {
            source.download(build, part);
            if (build.sha256() != null && !build.sha256().isBlank()) {
                String actual = sha256(part);
                if (!actual.equalsIgnoreCase(build.sha256())) {
                    throw new IOException("checksum mismatch for " + build.fileName());
                }
            }
            Files.move(
                    part,
                    root.resolve(build.fileName()),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE);
            LOGGER.info("cached {} for new rounds", build.fileName());
        } finally {
            Files.deleteIfExists(part);
        }
    }

    private void prune(String version) {
        List<CachedJar> old = cached().stream()
                .filter(jar -> jar.version().equals(version))
                .sorted(Comparator.comparingInt(CachedJar::build).reversed())
                .skip(KEEP_PER_VERSION)
                .toList();
        for (CachedJar jar : old) {
            try {
                Files.deleteIfExists(root.resolve(jar.fileName()));
                Files.deleteIfExists(aotCachePath(root.resolve(jar.fileName())));
            } catch (IOException e) {
                LOGGER.warn("could not remove the old {}", jar.fileName(), e);
            }
        }
    }

    private record CachedJar(String fileName, String version, int build) {}

    private List<CachedJar> cached() {
        if (!Files.isDirectory(root)) {
            return List.of();
        }
        try (Stream<Path> files = Files.list(root)) {
            return files.map(path -> path.getFileName().toString())
                    .map(JAR::matcher)
                    .filter(Matcher::matches)
                    .map(m -> new CachedJar(m.group(), m.group(1), Integer.parseInt(m.group(2))))
                    .toList();
        } catch (IOException e) {
            LOGGER.warn("could not list {}", root, e);
            return List.of();
        }
    }

    private boolean present(String fileName) {
        return Files.isRegularFile(root.resolve(fileName));
    }

    private static String key(String version) {
        return version == null ? "" : version.trim().toUpperCase(Locale.ROOT);
    }

    static int compareVersions(String left, String right) {
        String[] a = left.split("\\.");
        String[] b = right.split("\\.");
        for (int i = 0; i < Math.max(a.length, b.length); i++) {
            int x = i < a.length ? Integer.parseInt(a[i]) : 0;
            int y = i < b.length ? Integer.parseInt(b[i]) : 0;
            if (x != y) {
                return Integer.compare(x, y);
            }
        }
        return 0;
    }

    private static String sha256(Path file) throws IOException {
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is required by every Java platform", e);
        }
        try (InputStream in = Files.newInputStream(file)) {
            byte[] buffer = new byte[64 * 1024];
            int read;
            while ((read = in.read(buffer)) > 0) {
                digest.update(buffer, 0, read);
            }
        }
        return HexFormat.of().formatHex(digest.digest());
    }
}
