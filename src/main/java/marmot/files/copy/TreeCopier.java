package marmot.files.copy;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import marmot.adapter.docker.run.ContainerUser;

public final class TreeCopier {
    private static final Logger LOGGER = LoggerFactory.getLogger(TreeCopier.class);

    public static final Duration COPY_TIMEOUT = Duration.ofMinutes(10);

    private static final Duration DRAIN_WAIT = Duration.ofSeconds(5);

    private static final int OUTPUT_TAIL_BYTES = 4096;

    private final boolean linkJars;

    public TreeCopier(boolean linkJars) {
        this.linkJars = linkJars;
    }

    public void copyTree(Path source, Path destination) throws IOException, InterruptedException {
        copyTree(source, destination, true);
    }

    public void copyTree(Path source, Path destination, boolean shared) throws IOException, InterruptedException {
        if (linkJars) {
            CopyResult linked = runCp(source, destination, COPY_TIMEOUT, "cp", "-a", "--link", "--remove-destination");
            if (linked.ok()) {
                if (shared) {
                    unshareWritableFiles(source, destination);
                }
                return;
            }
            LOGGER.info("could not hard link {} into {} ({}), copying instead", source, destination, linked.output());
        }
        CopyResult copied = runCp(source, destination, COPY_TIMEOUT, "cp", "-a", "--reflink=auto");
        if (!copied.ok()) {
            throw new IOException("copying template " + source + " failed: " + copied.output());
        }
    }

    public long copySize(Path source) throws IOException {
        try (Stream<Path> tree = Files.walk(source)) {
            long total = 0;
            for (Path path : tree.filter(each -> Files.isRegularFile(each, LinkOption.NOFOLLOW_LINKS))
                    .filter(each -> !linkJars || !shareable(each))
                    .toList()) {
                total = saturatedAdd(total, size(path));
            }
            return total;
        }
    }

    public static void giveToContainerUser(Path directory) throws InterruptedException {
        if (!ContainerUser.chownRecursively(directory, COPY_TIMEOUT)) {
            LOGGER.warn(
                    "could not hand {} to {} - a server that runs its own jar may not be able to write it",
                    directory,
                    ContainerUser.UID_GID);
        }
    }

    public static long saturatedAdd(long a, long b) {
        long sum = a + b;
        return ((a ^ sum) & (b ^ sum)) < 0 ? Long.MAX_VALUE : sum;
    }

    public static long size(Path file) {
        try {
            return Files.size(file);
        } catch (IOException e) {
            return 0;
        }
    }

    static boolean shareable(Path file) {
        return file.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".jar");
    }

    public static CopyResult runCp(Path source, Path destination, Duration timeout, String... command)
            throws IOException, InterruptedException {
        List<String> args = new ArrayList<>(List.of(command));
        args.add(source + "/.");
        args.add(destination.toString());
        Process process = new ProcessBuilder(args).redirectErrorStream(true).start();
        OutputTail tail = new OutputTail(OUTPUT_TAIL_BYTES);
        Thread reader = Thread.ofVirtual().start(() -> {
            try (InputStream in = process.getInputStream()) {
                byte[] buffer = new byte[8192];
                int read;
                while ((read = in.read(buffer)) != -1) {
                    tail.write(buffer, read);
                }
            } catch (IOException e) {
                LOGGER.debug("copy output ended early", e);
            }
        });
        if (!process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS)) {
            process.destroyForcibly();
            process.waitFor(DRAIN_WAIT.toMillis(), TimeUnit.MILLISECONDS);
            reader.join(DRAIN_WAIT);
            throw new IOException("copying template " + source + " took longer than " + timeout + ": " + tail);
        }
        reader.join(DRAIN_WAIT);
        return new CopyResult(process.exitValue() == 0, tail.toString());
    }

    public record CopyResult(boolean ok, String output) {}

    private static final class OutputTail {
        private final byte[] ring;
        private long written;

        OutputTail(int capacity) {
            this.ring = new byte[capacity];
        }

        synchronized void write(byte[] bytes, int length) {
            for (int i = 0; i < length; i++) {
                ring[(int) (written++ % ring.length)] = bytes[i];
            }
        }

        @Override
        public synchronized String toString() {
            int length = (int) Math.min(written, ring.length);
            byte[] ordered = new byte[length];
            int start = (int) ((written - length) % ring.length);
            for (int i = 0; i < length; i++) {
                ordered[i] = ring[(start + i) % ring.length];
            }
            return new String(ordered, StandardCharsets.UTF_8).trim();
        }
    }

    private static void unshareWritableFiles(Path source, Path destination) throws IOException {
        List<Path> files;
        try (Stream<Path> tree = Files.walk(source)) {
            files = tree.filter(path -> Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS))
                    .filter(path -> !shareable(path))
                    .toList();
        }
        for (Path file : files) {
            Path target = destination.resolve(source.relativize(file).toString());
            if (!Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS) || !Files.isSameFile(file, target)) {
                continue;
            }
            Path copy = target.resolveSibling(target.getFileName() + ".marmot-copy");
            Files.copy(
                    file,
                    copy,
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.COPY_ATTRIBUTES,
                    LinkOption.NOFOLLOW_LINKS);
            Files.move(copy, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        }
    }
}
