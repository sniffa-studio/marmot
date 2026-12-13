package marmot.console;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.io.PipedInputStream;
import java.io.PipedOutputStream;
import java.io.SequenceInputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.Test;

class ConsoleFollowTest {

    private final List<List<String>> sent = new ArrayList<>();

    private final ConsoleFollow follow = new ConsoleFollow("srv1", "mc-proj1", sent::add);

    @Test
    void emitsLinesAsTheyWereWritten() throws Exception {
        follow.pump(stream("[Server] Starting\n[Server] Done\r\nlast"));

        assertEquals(List.of("[Server] Starting", "[Server] Done", "last"), lines());
    }

    @Test
    void truncatesAnOverlongLineAndKeepsReadingAfterIt() throws Exception {
        InputStream endless = new EndlessStream('a', 64L * 1024 * 1024);

        follow.pump(new SequenceInputStream(endless, stream("\nnext\n")));

        List<String> lines = lines();
        assertEquals(2, lines.size());
        assertEquals("a".repeat(ConsoleFollow.MAX_LINE_CHARS), lines.get(0));
        assertEquals("next", lines.get(1));
    }

    @Test
    void stripsControlCharactersButKeepsTabs() throws Exception {
        follow.pump(stream("\u001b[31mred\u001b[0m\tdone\u0000\u0007\u007f\n"));

        assertEquals(List.of("[31mred[0m\tdone"), lines());
    }

    @Test
    void capsTheBytesOfASingleBatch() throws Exception {
        String line = "b".repeat(ConsoleFollow.MAX_LINE_CHARS);
        int count = 100;
        follow.pump(stream((line + "\n").repeat(count)));

        assertTrue(sent.size() > 1, "expected the lines to be split over several batches");
        for (List<String> batch : sent) {
            int bytes = batch.stream()
                    .mapToInt(l -> l.getBytes(StandardCharsets.UTF_8).length)
                    .sum();
            assertTrue(bytes <= ConsoleFollow.MAX_BATCH_BYTES, "batch of " + bytes + " bytes is over the cap");
        }
        assertEquals(count, lines().size());
    }

    @Test
    void aLastLineIsSentWithoutWaitingForTheNextOne() throws Exception {
        PipedOutputStream server = new PipedOutputStream();
        PipedInputStream console = new PipedInputStream(server);
        Thread reader = new Thread(() -> {
            try {
                follow.pump(console);
            } catch (Exception ignored) {
                return;
            }
        });
        reader.start();

        server.write("[Server] Done (5.2s)!\n".getBytes(StandardCharsets.UTF_8));
        server.flush();
        Awaitility.await()
                .atMost(Duration.ofSeconds(2))
                .pollInterval(Duration.ofMillis(20))
                .until(() -> {
                    follow.flushPending();
                    return !lines().isEmpty();
                });

        assertEquals(List.of("[Server] Done (5.2s)!"), lines());
        server.close();
        reader.join(2000);
    }

    @Test
    void aFirstFollowShowsTheBacklogAndALaterOneOnlyWhatIsNew() {
        assertEquals(
                List.of("docker", "logs", "-f", "--tail", "200", "mc-proj1"),
                ConsoleFollow.command("mc-proj1", null));
        assertEquals(
                List.of("docker", "logs", "-f", "--since", "1791960000.000000005", "mc-proj1"),
                ConsoleFollow.command("mc-proj1", Instant.ofEpochSecond(1791960000L, 5)));
    }

    private List<String> lines() {
        return sent.stream().flatMap(List::stream).toList();
    }

    private static InputStream stream(String text) {
        return new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8));
    }

    private static final class EndlessStream extends InputStream {

        private final byte value;
        private long remaining;

        private EndlessStream(char value, long length) {
            this.value = (byte) value;
            this.remaining = length;
        }

        @Override
        public int read() {
            if (remaining <= 0) {
                return -1;
            }
            remaining--;
            return value;
        }

        @Override
        public int read(byte[] target, int offset, int length) {
            if (remaining <= 0) {
                return -1;
            }
            int count = (int) Math.min(length, remaining);
            Arrays.fill(target, offset, offset + count, value);
            remaining -= count;
            return count;
        }
    }
}
