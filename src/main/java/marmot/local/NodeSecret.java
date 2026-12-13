package marmot.local;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.SecureRandom;

public final class NodeSecret {
    static final int BYTES = 32;

    private NodeSecret() {}

    public static byte[] loadOrCreate(Path file) throws IOException {
        if (Files.isRegularFile(file)) {
            byte[] existing = Files.readAllBytes(file);
            if (existing.length >= BYTES) {
                return existing;
            }
        }
        Files.createDirectories(file.getParent());
        byte[] secret = new byte[BYTES];
        new SecureRandom().nextBytes(secret);
        Path temp = file.resolveSibling(file.getFileName() + ".tmp");
        Files.write(temp, secret);
        restrict(temp);
        Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        return secret;
    }

    private static void restrict(Path file) throws IOException {
        try {
            Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rw-------"));
        } catch (UnsupportedOperationException e) {
            return;
        }
    }
}
