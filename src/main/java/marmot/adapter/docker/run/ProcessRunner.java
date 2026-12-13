package marmot.adapter.docker.run;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.TimeUnit;

public final class ProcessRunner {
    private static final Duration DRAIN_WAIT = Duration.ofSeconds(5);

    public record Result(int exitCode, String output) {}

    private ProcessRunner() {}

    @SuppressWarnings("EmptyCatch")
    public static Result run(Duration timeout, String... command) throws IOException, InterruptedException {
        Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        Thread reader = Thread.ofVirtual().start(() -> {
            try (InputStream in = process.getInputStream()) {
                in.transferTo(output);
            } catch (IOException ignored) {
            }
        });

        if (!process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS)) {
            process.destroyForcibly();
            process.waitFor(DRAIN_WAIT.toMillis(), TimeUnit.MILLISECONDS);
            reader.join(DRAIN_WAIT);
            throw new IOException(String.join(" ", CommandRedaction.redacted(command)) + " did not finish within "
                    + timeout.toSeconds() + "s and was stopped");
        }
        reader.join(DRAIN_WAIT);
        return new Result(process.exitValue(), output.toString(StandardCharsets.UTF_8));
    }
}
