package marmot.adapter.docker.events;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class DockerEvents {
    public record Event(String action, String container) {}

    @FunctionalInterface
    public interface Source {
        Process start() throws IOException;
    }

    public static final List<String> COMMAND = List.of(
            "docker",
            "events",
            "--filter",
            "type=container",
            "--filter",
            "event=die",
            "--format",
            "{{.Action}} {{.Actor.Attributes.name}}");

    private static final Logger LOGGER = LoggerFactory.getLogger(DockerEvents.class);

    private static final Duration RETRY = Duration.ofSeconds(5);

    private final Source source;
    private final Consumer<Event> listener;
    private volatile boolean running = true;
    private volatile Process process;

    public DockerEvents(Source source, Consumer<Event> listener) {
        this.source = source;
        this.listener = listener;
    }

    public static DockerEvents fromCli(Consumer<Event> listener) {
        return new DockerEvents(
                () -> new ProcessBuilder(COMMAND).redirectErrorStream(true).start(), listener);
    }

    public void start() {
        Thread.ofPlatform().daemon().name("marmot-docker-events").start(this::follow);
    }

    public void stop() {
        running = false;
        Process current = process;
        if (current != null) {
            current.destroy();
        }
    }

    void follow() {
        while (running) {
            try {
                readOnce();
            } catch (IOException e) {
                LOGGER.warn("docker events stopped ({}), following again in {}s", e.getMessage(), RETRY.toSeconds());
            }
            if (!running) {
                return;
            }
            try {
                Thread.sleep(RETRY.toMillis());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }

    void readOnce() throws IOException {
        process = source.start();
        try (BufferedReader reader =
                new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                parse(line).ifPresent(event -> {
                    try {
                        listener.accept(event);
                    } catch (RuntimeException e) {
                        LOGGER.warn("handling {} failed", event, e);
                    }
                });
            }
        } finally {
            process.destroy();
        }
    }

    static Optional<Event> parse(String line) {
        String[] parts = line.trim().split("\\s+");
        if (parts.length != 2 || parts[0].isBlank() || parts[1].isBlank()) {
            return Optional.empty();
        }
        return Optional.of(new Event(parts[0], parts[1]));
    }
}
