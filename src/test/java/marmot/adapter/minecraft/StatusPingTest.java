package marmot.adapter.minecraft;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import org.junit.jupiter.api.Test;

class StatusPingTest {
    @Test
    void handshakeAsksForTheStatus() throws IOException {
        byte[] packet = StatusPing.handshake("a", 25565);

        assertArrayEquals(new byte[] {11, 0, -1, -1, -1, -1, 15, 1, 'a', 0x63, (byte) 0xDD, 1}, packet);
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(packet));
        assertTrue(StatusPing.readVarInt(in) == packet.length - 1);
    }

    @Test
    @SuppressWarnings("EmptyCatch")
    void aServerThatAnswersIsAlive() throws Exception {
        try (ServerSocket server = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            Thread answer = Thread.ofVirtual().start(() -> {
                try (Socket client = server.accept()) {
                    InputStream in = client.getInputStream();
                    in.readNBytes(StatusPing.handshake("127.0.0.1", server.getLocalPort()).length + 2);
                    OutputStream out = client.getOutputStream();
                    out.write(new byte[] {3, 0, 1, '{'});
                    out.flush();
                } catch (IOException ignored) {
                }
            });
            assertTrue(StatusPing.answers("127.0.0.1", server.getLocalPort()));
            answer.join();
        }
    }

    @Test
    void aClosedPortIsNotAlive() throws IOException {
        int port;
        try (ServerSocket server = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            port = server.getLocalPort();
        }
        assertFalse(StatusPing.answers("127.0.0.1", port));
    }
}
