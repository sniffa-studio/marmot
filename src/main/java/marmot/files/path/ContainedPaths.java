package marmot.files.path;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

public final class ContainedPaths {

    private ContainedPaths() {}

    public static Path checked(Path base, Path target) throws IOException {
        Path root = base.toAbsolutePath().normalize();
        Path resolved = target.toAbsolutePath().normalize();
        if (!resolved.startsWith(root) || resolved.equals(root)) {
            throw new IOException(target + " is not inside " + base);
        }
        Path current = root;
        for (Path name : root.relativize(resolved)) {
            current = current.resolve(name);
            if (Files.isSymbolicLink(current)) {
                throw new IOException("refusing to follow the symlink " + current);
            }
            if (!Files.exists(current, LinkOption.NOFOLLOW_LINKS)) {
                break;
            }
        }
        return resolved;
    }

    public static void createDirectories(Path base, Path directory) throws IOException {
        Path checked = checked(base, directory);
        Files.createDirectories(checked);
        if (!checked.toRealPath().startsWith(base.toRealPath())) {
            throw new IOException(directory + " resolved outside " + base);
        }
    }

    public static boolean isRegularFile(Path base, Path file) throws IOException {
        return Files.isRegularFile(checked(base, file), LinkOption.NOFOLLOW_LINKS);
    }

    public static byte[] read(Path base, Path file, int maxBytes) throws IOException {
        Path checked = checked(base, file);
        try (InputStream in = Files.newInputStream(checked, LinkOption.NOFOLLOW_LINKS)) {
            byte[] content = in.readNBytes(maxBytes + 1);
            if (content.length > maxBytes) {
                throw new IOException(file + " is larger than " + maxBytes + " bytes");
            }
            return content;
        }
    }

    public static String readString(Path base, Path file, int maxBytes) throws IOException {
        return new String(read(base, file, maxBytes), StandardCharsets.UTF_8);
    }

    public static OutputStream newOutputStream(Path base, Path file) throws IOException {
        return Files.newOutputStream(
                checked(base, file),
                StandardOpenOption.CREATE,
                StandardOpenOption.WRITE,
                StandardOpenOption.TRUNCATE_EXISTING,
                LinkOption.NOFOLLOW_LINKS);
    }

    public static void writeString(Path base, Path file, String content) throws IOException {
        try (OutputStream out = newOutputStream(base, file)) {
            out.write(content.getBytes(StandardCharsets.UTF_8));
        }
    }
}
