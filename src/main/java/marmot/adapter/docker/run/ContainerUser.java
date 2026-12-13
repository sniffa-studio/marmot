package marmot.adapter.docker.run;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class ContainerUser {
    public static final String UID_GID = "1000:1000";

    private static final Logger LOGGER = LoggerFactory.getLogger(ContainerUser.class);

    private ContainerUser() {}

    public static boolean chown(Path path, Duration timeout) throws InterruptedException {
        return run(command(path, false), path, timeout);
    }

    public static boolean chownRecursively(Path path, Duration timeout) throws InterruptedException {
        return run(command(path, true), path, timeout);
    }

    static List<String> command(Path path, boolean recursive) {
        return recursive
                ? List.of("chown", "-R", UID_GID, path.toString())
                : List.of("chown", "-h", UID_GID, path.toString());
    }

    private static boolean run(List<String> command, Path path, Duration timeout) throws InterruptedException {
        Process process;
        try {
            process = new ProcessBuilder(command)
                    .redirectErrorStream(true)
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .start();
        } catch (IOException e) {
            LOGGER.warn("could not run chown on {}", path, e);
            return false;
        }
        if (!process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS)) {
            process.destroyForcibly();
            LOGGER.warn("chown of {} did not finish in {}s", path, timeout.toSeconds());
            return false;
        }
        if (process.exitValue() != 0) {
            LOGGER.warn("chown of {} to {} exited with {}", path, UID_GID, process.exitValue());
            return false;
        }
        return true;
    }
}
