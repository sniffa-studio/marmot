package marmot.adapter.docker.http;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.StandardProtocolFamily;
import java.net.UnixDomainSocketAddress;
import java.nio.ByteBuffer;
import java.nio.channels.AsynchronousCloseException;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Locale;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

public final class UnixHttp {
    @SuppressWarnings("ArrayRecordComponent")
    public record Response(int status, byte[] body) {
        public String text() {
            return new String(body, StandardCharsets.UTF_8);
        }
    }

    private static final ScheduledExecutorService TIMEOUTS = Executors.newSingleThreadScheduledExecutor(
            Thread.ofPlatform().daemon().name("docker-api-timeouts").factory());
    private static final byte[] HEADER_END = {'\r', '\n', '\r', '\n'};

    private final Path socket;

    public UnixHttp(Path socket) {
        this.socket = socket;
    }

    public boolean available() {
        return Files.exists(socket);
    }

    public Response send(String method, String path, Duration timeout) throws IOException {
        try (SocketChannel channel = SocketChannel.open(StandardProtocolFamily.UNIX)) {
            ScheduledFuture<?> deadline =
                    TIMEOUTS.schedule(() -> closeQuietly(channel), timeout.toMillis(), TimeUnit.MILLISECONDS);
            try {
                channel.connect(UnixDomainSocketAddress.of(socket));
                String request = method + " " + path + " HTTP/1.1\r\nHost: docker\r\nConnection: close\r\n"
                        + "Content-Length: 0\r\n\r\n";
                ByteBuffer out = ByteBuffer.wrap(request.getBytes(StandardCharsets.US_ASCII));
                while (out.hasRemaining()) {
                    channel.write(out);
                }
                ByteArrayOutputStream raw = new ByteArrayOutputStream();
                ByteBuffer in = ByteBuffer.allocate(64 * 1024);
                while (channel.read(in) >= 0) {
                    in.flip();
                    raw.write(in.array(), 0, in.limit());
                    in.clear();
                }
                return parse(raw.toByteArray());
            } catch (AsynchronousCloseException e) {
                throw new IOException(method + " " + path + " took longer than " + timeout.toSeconds() + " s", e);
            } finally {
                deadline.cancel(false);
            }
        }
    }

    static Response parse(byte[] raw) throws IOException {
        int headerEnd = indexOf(raw, HEADER_END, 0);
        if (headerEnd < 0) {
            throw new IOException("docker sent no complete answer");
        }
        String[] headers = new String(raw, 0, headerEnd, StandardCharsets.ISO_8859_1).split("\r\n");
        String[] statusLine = headers[0].split(" ", 3);
        if (statusLine.length < 2) {
            throw new IOException("docker sent an unreadable status line: " + headers[0]);
        }
        int status = Integer.parseInt(statusLine[1]);
        boolean chunked = false;
        int length = -1;
        for (int i = 1; i < headers.length; i++) {
            String header = headers[i].toLowerCase(Locale.ROOT);
            if (header.startsWith("transfer-encoding:") && header.contains("chunked")) {
                chunked = true;
            } else if (header.startsWith("content-length:")) {
                length = Integer.parseInt(
                        header.substring("content-length:".length()).trim());
            }
        }
        int start = headerEnd + HEADER_END.length;
        if (chunked) {
            return new Response(status, dechunk(raw, start));
        }
        int end = length >= 0 ? Math.min(raw.length, start + length) : raw.length;
        byte[] body = new byte[Math.max(0, end - start)];
        System.arraycopy(raw, start, body, 0, body.length);
        return new Response(status, body);
    }

    private static byte[] dechunk(byte[] raw, int position) throws IOException {
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        while (position < raw.length) {
            int lineEnd = indexOf(raw, new byte[] {'\r', '\n'}, position);
            if (lineEnd < 0) {
                break;
            }
            String sizeText = new String(raw, position, lineEnd - position, StandardCharsets.US_ASCII);
            int semicolon = sizeText.indexOf(';');
            int size = Integer.parseInt((semicolon < 0 ? sizeText : sizeText.substring(0, semicolon)).trim(), 16);
            if (size == 0) {
                break;
            }
            int chunkStart = lineEnd + 2;
            if (chunkStart + size > raw.length) {
                throw new IOException("docker cut its answer short");
            }
            body.write(raw, chunkStart, size);
            position = chunkStart + size + 2;
        }
        return body.toByteArray();
    }

    private static int indexOf(byte[] data, byte[] pattern, int from) {
        outer:
        for (int i = from; i <= data.length - pattern.length; i++) {
            for (int j = 0; j < pattern.length; j++) {
                if (data[i + j] != pattern[j]) {
                    continue outer;
                }
            }
            return i;
        }
        return -1;
    }

    @SuppressWarnings("EmptyCatch")
    private static void closeQuietly(SocketChannel channel) {
        try {
            channel.close();
        } catch (IOException ignored) {
        }
    }
}
