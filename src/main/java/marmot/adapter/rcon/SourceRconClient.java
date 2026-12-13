package marmot.adapter.rcon;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import marmot.application.port.runtime.RconClient;

public final class SourceRconClient implements RconClient {
    private static final int SERVERDATA_AUTH = 3;
    private static final int SERVERDATA_AUTH_RESPONSE = 2;
    private static final int SERVERDATA_EXECCOMMAND = 2;
    private static final int MIN_PACKET_LENGTH = 4 + 4 + 2;
    private static final int MAX_PACKET_LENGTH = 4096 + 14;

    private final Socket socket;
    private final DataInputStream in;
    private final DataOutputStream out;
    private int nextRequestId = 1;

    private SourceRconClient(Socket socket) throws IOException {
        this.socket = socket;
        this.in = new DataInputStream(socket.getInputStream());
        this.out = new DataOutputStream(socket.getOutputStream());
    }

    public static SourceRconClient connect(String host, int port, String password, Duration timeout)
            throws IOException {
        Socket socket = new Socket();
        socket.connect(new InetSocketAddress(host, port), (int) timeout.toMillis());
        socket.setSoTimeout((int) timeout.toMillis());
        SourceRconClient client = new SourceRconClient(socket);
        try {
            client.authenticate(password);
        } catch (IOException e) {
            client.close();
            throw e;
        }
        return client;
    }

    private void authenticate(String password) throws IOException {
        int requestId = nextRequestId++;
        sendPacket(requestId, SERVERDATA_AUTH, password);

        Packet first = readPacket();
        Packet response = first.type() == SERVERDATA_AUTH_RESPONSE ? first : readPacket();
        if (response.id() != requestId) {
            throw new IOException("RCON authentication failed (wrong password)");
        }
    }

    @Override
    public String sendCommand(String command) throws IOException {
        sendPacket(nextRequestId++, SERVERDATA_EXECCOMMAND, command);
        return readPacket().body();
    }

    private void sendPacket(int id, int type, String body) throws IOException {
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

    private Packet readPacket() throws IOException {
        byte[] lengthBytes = new byte[4];
        in.readFully(lengthBytes);
        int length = ByteBuffer.wrap(lengthBytes).order(ByteOrder.LITTLE_ENDIAN).getInt();
        if (length < MIN_PACKET_LENGTH || length > MAX_PACKET_LENGTH) {
            throw new IOException("RCON packet length " + length + " is outside the allowed range " + MIN_PACKET_LENGTH
                    + ".." + MAX_PACKET_LENGTH);
        }
        byte[] rest = new byte[length];
        in.readFully(rest);
        ByteBuffer buffer = ByteBuffer.wrap(rest).order(ByteOrder.LITTLE_ENDIAN);
        int id = buffer.getInt();
        int type = buffer.getInt();
        byte[] bodyBytes = new byte[length - 4 - 4 - 2];
        buffer.get(bodyBytes);
        return new Packet(id, type, new String(bodyBytes, StandardCharsets.UTF_8));
    }

    @Override
    public void close() throws IOException {
        socket.close();
    }

    private record Packet(int id, int type, String body) {}
}
