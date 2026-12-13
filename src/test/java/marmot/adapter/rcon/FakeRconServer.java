package marmot.adapter.rcon;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.jspecify.annotations.Nullable;

final class FakeRconServer implements AutoCloseable {
    private static final int SERVERDATA_AUTH = 3;
    private static final int SERVERDATA_AUTH_RESPONSE = 2;
    private static final int SERVERDATA_RESPONSE_VALUE = 0;

    private final ServerSocket serverSocket;
    private final String expectedPassword;
    private final List<String> commandsReceived = new CopyOnWriteArrayList<>();
    private final Thread thread;
    private volatile String responseText = "";
    private volatile @Nullable Integer forgedLength;

    private FakeRconServer(ServerSocket serverSocket, String expectedPassword) {
        this.serverSocket = serverSocket;
        this.expectedPassword = expectedPassword;
        this.thread = new Thread(this::serveOneConnection, "fake-rcon-server");
        this.thread.setDaemon(true);
    }

    static FakeRconServer start(String expectedPassword) throws IOException {
        FakeRconServer server = new FakeRconServer(new ServerSocket(0), expectedPassword);
        server.thread.start();
        return server;
    }

    int port() {
        return serverSocket.getLocalPort();
    }

    List<String> commandsReceived() {
        return new ArrayList<>(commandsReceived);
    }

    void respondWith(String text) {
        this.responseText = text;
    }

    void respondWithLength(int length) {
        this.forgedLength = length;
    }

    @SuppressWarnings("EmptyCatch")
    private void serveOneConnection() {
        try (Socket socket = serverSocket.accept()) {
            DataInputStream in = new DataInputStream(socket.getInputStream());
            DataOutputStream out = new DataOutputStream(socket.getOutputStream());

            Packet auth = readPacket(in);
            boolean authOk = auth.type() == SERVERDATA_AUTH && auth.body().equals(expectedPassword);
            writePacket(out, authOk ? auth.id() : -1, SERVERDATA_AUTH_RESPONSE, "");

            if (!authOk) {
                return;
            }
            while (!socket.isClosed()) {
                Packet command = readPacket(in);
                commandsReceived.add(command.body());
                Integer length = forgedLength;
                if (length != null) {
                    writeLength(out, length);
                    continue;
                }
                writePacket(out, command.id(), SERVERDATA_RESPONSE_VALUE, responseText);
            }
        } catch (IOException e) {
        }
    }

    private static Packet readPacket(DataInputStream in) throws IOException {
        byte[] lengthBytes = new byte[4];
        in.readFully(lengthBytes);
        int length = ByteBuffer.wrap(lengthBytes).order(ByteOrder.LITTLE_ENDIAN).getInt();
        byte[] rest = new byte[length];
        in.readFully(rest);
        ByteBuffer buffer = ByteBuffer.wrap(rest).order(ByteOrder.LITTLE_ENDIAN);
        int id = buffer.getInt();
        int type = buffer.getInt();
        byte[] bodyBytes = new byte[length - 4 - 4 - 2];
        buffer.get(bodyBytes);
        return new Packet(id, type, new String(bodyBytes, StandardCharsets.UTF_8));
    }

    private static void writePacket(DataOutputStream out, int id, int type, String body) throws IOException {
        byte[] bodyBytes = body.getBytes(StandardCharsets.UTF_8);
        int length = 4 + 4 + bodyBytes.length + 2;
        ByteBuffer buffer = ByteBuffer.allocate(4 + length).order(ByteOrder.LITTLE_ENDIAN);
        buffer.putInt(length);
        buffer.putInt(id);
        buffer.putInt(type);
        buffer.put(bodyBytes);
        buffer.put((byte) 0);
        buffer.put((byte) 0);
        out.write(buffer.array());
        out.flush();
    }

    private static void writeLength(DataOutputStream out, int length) throws IOException {
        out.write(ByteBuffer.allocate(4)
                .order(ByteOrder.LITTLE_ENDIAN)
                .putInt(length)
                .array());
        out.flush();
    }

    @Override
    public void close() throws IOException {
        serverSocket.close();
    }

    private record Packet(int id, int type, String body) {}
}
