package marmot.adapter.rcon;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.time.Duration;
import java.util.List;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.Test;

class SourceRconClientTest {
    @Test
    void authenticatesAndSendsCommands() throws Exception {
        try (FakeRconServer server = FakeRconServer.start("correct-password");
                SourceRconClient client = SourceRconClient.connect(
                        "127.0.0.1", server.port(), "correct-password", Duration.ofSeconds(2))) {
            client.sendCommand("say hello");
            client.sendCommand("say world");

            awaitCommandCount(server, 2);
            assertEquals(List.of("say hello", "say world"), server.commandsReceived());
        }
    }

    @Test
    void returnsTheServersResponseText() throws Exception {
        try (FakeRconServer server = FakeRconServer.start("correct-password");
                SourceRconClient client = SourceRconClient.connect(
                        "127.0.0.1", server.port(), "correct-password", Duration.ofSeconds(2))) {
            server.respondWith("There are 2 of a max of 20 players online: Alice, Bob");

            String response = client.sendCommand("list");

            assertEquals("There are 2 of a max of 20 players online: Alice, Bob", response);
        }
    }

    @Test
    void wrongPasswordFailsToConnect() throws Exception {
        try (FakeRconServer server = FakeRconServer.start("correct-password")) {
            assertThrows(
                    IOException.class,
                    () -> SourceRconClient.connect(
                            "127.0.0.1", server.port(), "wrong-password", Duration.ofSeconds(2)));
        }
    }

    @Test
    void parsesAResponseWithTheLargestAllowedBody() throws Exception {
        try (FakeRconServer server = FakeRconServer.start("correct-password");
                SourceRconClient client = SourceRconClient.connect(
                        "127.0.0.1", server.port(), "correct-password", Duration.ofSeconds(2))) {
            String body = "a".repeat(4096);
            server.respondWith(body);

            assertEquals(body, client.sendCommand("list"));
        }
    }

    @Test
    void rejectsAResponseLengthAboveTheProtocolMaximum() throws Exception {
        for (int length : new int[] {4111, 1 << 20, Integer.MAX_VALUE}) {
            assertForgedLengthIsRejected(length);
        }
    }

    @Test
    void rejectsAResponseLengthBelowTheProtocolMinimum() throws Exception {
        for (int length : new int[] {9, 0, -1, Integer.MIN_VALUE}) {
            assertForgedLengthIsRejected(length);
        }
    }

    private void assertForgedLengthIsRejected(int length) throws Exception {
        try (FakeRconServer server = FakeRconServer.start("correct-password");
                SourceRconClient client = SourceRconClient.connect(
                        "127.0.0.1", server.port(), "correct-password", Duration.ofSeconds(2))) {
            server.respondWithLength(length);

            IOException error = assertThrows(IOException.class, () -> client.sendCommand("list"));
            assertThat(error).hasMessageContaining(String.valueOf(length));
        }
    }

    private void awaitCommandCount(FakeRconServer server, int expected) throws InterruptedException {
        Awaitility.await()
                .atMost(Duration.ofSeconds(2))
                .until(() -> server.commandsReceived().size() >= expected);
        assertTrue(
                server.commandsReceived().size() >= expected,
                "expected " + expected + " commands, got " + server.commandsReceived());
    }
}
