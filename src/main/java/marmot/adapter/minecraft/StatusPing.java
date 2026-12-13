package marmot.adapter.minecraft;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

public final class StatusPing {
    private static final Duration TIMEOUT = Duration.ofSeconds(5);
    private static final int STATUS_STATE = 1;

    private StatusPing() {}

    public static boolean answers(String host, int port) {
        try (Socket socket = new Socket()) {
            int timeout = (int) TIMEOUT.toMillis();
            socket.connect(new InetSocketAddress(host, port), timeout);
            socket.setSoTimeout(timeout);
            OutputStream out = socket.getOutputStream();
            out.write(handshake(host, port));
            out.write(new byte[] {1, 0});
            out.flush();
            DataInputStream in = new DataInputStream(socket.getInputStream());
            return readVarInt(in) > 0 && readVarInt(in) == 0;
        } catch (IOException e) {
            return false;
        }
    }

    static byte[] handshake(String host, int port) {
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        writeVarInt(body, 0);
        writeVarInt(body, -1);
        byte[] name = host.getBytes(StandardCharsets.UTF_8);
        writeVarInt(body, name.length);
        body.writeBytes(name);
        body.write((port >> 8) & 0xFF);
        body.write(port & 0xFF);
        writeVarInt(body, STATUS_STATE);
        ByteArrayOutputStream packet = new ByteArrayOutputStream();
        writeVarInt(packet, body.size());
        packet.writeBytes(body.toByteArray());
        return packet.toByteArray();
    }

    static void writeVarInt(ByteArrayOutputStream out, int value) {
        while ((value & ~0x7F) != 0) {
            out.write((value & 0x7F) | 0x80);
            value >>>= 7;
        }
        out.write(value);
    }

    static int readVarInt(DataInputStream in) throws IOException {
        int value = 0;
        for (int shift = 0; shift < 35; shift += 7) {
            int b = in.readUnsignedByte();
            value |= (b & 0x7F) << shift;
            if ((b & 0x80) == 0) {
                return value;
            }
        }
        throw new IOException("varint too long");
    }
}
