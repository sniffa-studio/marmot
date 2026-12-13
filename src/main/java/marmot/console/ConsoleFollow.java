package marmot.console;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

final class ConsoleFollow implements ConsoleStreamer.Follow {

    private static final Logger LOGGER = LoggerFactory.getLogger(ConsoleFollow.class);

    private static final long FLUSH_MILLIS = 250;

    private static final int MAX_BATCH = 200;

    static final int MAX_BATCH_BYTES = 256 * 1024;

    static final int MAX_LINE_CHARS = 8 * 1024;

    private static final int BACKLOG_LINES = 200;

    private final String serverId;
    private final String containerName;
    private final Consumer<List<String>> send;
    private final Instant since;

    private volatile Process process;
    private volatile Thread reader;
    private volatile boolean stopped;
    private volatile boolean finished;

    private final List<String> pending = new ArrayList<>();
    private final Object sendOrder = new Object();
    private int pendingBytes;

    private volatile Instant endedAt;

    ConsoleFollow(String serverId, String containerName, Consumer<List<String>> send) {
        this(serverId, containerName, null, send);
    }

    ConsoleFollow(String serverId, String containerName, Instant since, Consumer<List<String>> send) {
        this.serverId = serverId;
        this.containerName = containerName;
        this.since = since;
        this.send = send;
    }

    static List<String> command(String containerName, Instant since) {
        if (since == null) {
            return List.of("docker", "logs", "-f", "--tail", String.valueOf(BACKLOG_LINES), containerName);
        }
        String seconds = since.getEpochSecond() + "." + String.format("%09d", since.getNano());
        return List.of("docker", "logs", "-f", "--since", seconds, containerName);
    }

    void start() {
        try {
            process = new ProcessBuilder(command(containerName, since))
                    .redirectErrorStream(true)
                    .start();
        } catch (Exception e) {
            LOGGER.warn("could not follow the console of {}", containerName, e);
            finished = true;
            return;
        }

        reader = new Thread(this::pump, "marmot-console-" + containerName);
        reader.setDaemon(true);
        reader.start();
        Thread ticker = new Thread(this::tick, "marmot-console-flush-" + containerName);
        ticker.setDaemon(true);
        ticker.start();
        LOGGER.info("following the console of {}", containerName);
    }

    private void pump() {
        try (InputStream output = process.getInputStream()) {
            pump(output);
        } catch (Exception e) {
            if (!stopped) {
                LOGGER.warn("the console follow for {} ended unexpectedly", containerName, e);
            }
        } finally {
            endedAt = Instant.now();
            finished = true;
            if (!stopped) {

                LOGGER.info("the console of {} ended - the container is no longer running", containerName);
            }
        }
    }

    void pump(InputStream output) throws IOException {
        try (BoundedLineReader lines = new BoundedLineReader(new InputStreamReader(output, StandardCharsets.UTF_8))) {
            String line;
            while ((line = lines.readLine()) != null) {
                add(line);
            }
        } finally {
            flushPending();
        }
    }

    private void add(String line) {
        int lineBytes = line.getBytes(StandardCharsets.UTF_8).length;
        boolean flushFirst;
        synchronized (this) {
            flushFirst = !pending.isEmpty() && pendingBytes + lineBytes > MAX_BATCH_BYTES;
        }
        if (flushFirst) {
            flushPending();
        }
        boolean full;
        synchronized (this) {
            pending.add(line);
            pendingBytes += lineBytes;
            full = pending.size() >= MAX_BATCH || pendingBytes >= MAX_BATCH_BYTES;
        }
        if (full) {
            flushPending();
        }
    }

    void flushPending() {
        synchronized (sendOrder) {
            List<String> toSend;
            synchronized (this) {
                if (pending.isEmpty()) {
                    return;
                }
                toSend = List.copyOf(pending);
                pending.clear();
                pendingBytes = 0;
            }
            try {
                send.accept(toSend);
            } catch (Exception e) {
                LOGGER.warn("could not send {} console line(s) for server {}", toSend.size(), serverId, e);
            }
        }
    }

    private void tick() {
        while (!finished && !stopped) {
            try {
                Thread.sleep(FLUSH_MILLIS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
            flushPending();
        }
    }

    @Override
    public boolean finished() {
        return finished;
    }

    @Override
    public Instant endedAt() {
        return endedAt;
    }

    @Override
    public void stop() {
        stopped = true;
        Process running = process;
        if (running != null) {

            running.destroy();
        }
    }

    private static final class BoundedLineReader implements AutoCloseable {

        private final Reader in;
        private final char[] buffer = new char[8192];
        private int position;
        private int limit;
        private boolean skipLineFeed;

        private BoundedLineReader(Reader in) {
            this.in = in;
        }

        String readLine() throws IOException {
            StringBuilder line = new StringBuilder();
            boolean seen = false;
            while (true) {
                if (position >= limit) {
                    int read = in.read(buffer, 0, buffer.length);
                    if (read < 0) {
                        return seen ? finish(line) : null;
                    }
                    position = 0;
                    limit = read;
                    continue;
                }
                char c = buffer[position++];
                if (skipLineFeed) {
                    skipLineFeed = false;
                    if (c == '\n') {
                        continue;
                    }
                }
                if (c == '\n') {
                    return finish(line);
                }
                if (c == '\r') {
                    skipLineFeed = true;
                    return finish(line);
                }
                seen = true;
                if (line.length() < MAX_LINE_CHARS && (c == '\t' || !Character.isISOControl(c))) {
                    line.append(c);
                }
            }
        }

        private static String finish(StringBuilder line) {
            int end = line.length();
            if (end > 0 && Character.isHighSurrogate(line.charAt(end - 1))) {
                line.setLength(end - 1);
            }
            return line.toString();
        }

        @Override
        public void close() throws IOException {
            in.close();
        }
    }
}
