package marmot.files;

import java.nio.file.Path;
import marmot.files.directory.ServerDirectories;

public final class TestDirectories {

    private TestDirectories() {}

    public static ServerDirectories under(Path root) {
        return new ServerDirectories(
                root.resolve("servers").toString(),
                root.resolve("run").toString(),
                root.resolve("templates").toString(),
                true,
                root.resolve("artifacts").toString());
    }
}
