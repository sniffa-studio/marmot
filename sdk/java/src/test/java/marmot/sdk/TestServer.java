package marmot.sdk;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;

final class TestServer implements AutoCloseable {
    static final String TOKEN = "sdk-test-token";

    private final Process process;
    private final int port;

    private TestServer(Process process, int port) {
        this.process = process;
        this.port = port;
    }

    static TestServer start() throws IOException {
        String script = System.getProperty("marmot.testServer");
        Process process = new ProcessBuilder(script, "--port", "0", "--token", TOKEN)
                .redirectErrorStream(true)
                .start();
        BufferedReader output = new BufferedReader(
                new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8));
        String line;
        while ((line = output.readLine()) != null) {
            if (line.startsWith("listening on ")) {
                int port = Integer.parseInt(line.substring("listening on ".length()).trim());
                Thread drain = new Thread(() -> output.lines().forEach(ignored -> {}));
                drain.setDaemon(true);
                drain.start();
                return new TestServer(process, port);
            }
        }
        throw new IOException("the test server stopped before it listened");
    }

    String url() {
        return "http://127.0.0.1:" + port;
    }

    @Override
    public void close() throws InterruptedException {
        process.destroy();
        if (!process.waitFor(10, TimeUnit.SECONDS)) {
            process.destroyForcibly();
        }
    }
}
