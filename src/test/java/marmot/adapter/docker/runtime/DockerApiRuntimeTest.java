package marmot.adapter.docker.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.StandardProtocolFamily;
import java.net.UnixDomainSocketAddress;
import java.nio.ByteBuffer;
import java.nio.channels.ServerSocketChannel;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import marmot.domain.container.ContainerSnapshot;
import marmot.domain.container.ContainerStats;

class DockerApiRuntimeTest {
    private ServerSocketChannel server;
    private final List<String> requests = new CopyOnWriteArrayList<>();

    @AfterEach
    void close() throws IOException {
        if (server != null) {
            server.close();
        }
    }

    @Test
    void inspectsOverTheSocketAndTreatsAMissingContainerAsMissing(@TempDir Path dir) throws Exception {
        DockerApiRuntime docker = client(
                dir,
                request -> request.startsWith("GET /containers/race-1/json")
                        ? reply(200, "{\"State\":{\"Running\":true,\"Paused\":false,\"ExitCode\":0},\"Config\":{}}")
                        : reply(404, "{\"message\":\"No such container\"}"));

        Map<String, ContainerSnapshot> found = docker.inspectAll(List.of("race-1", "race-2"));

        assertTrue(found.get("race-1").running());
        assertFalse(found.get("race-2").exists());
    }

    @Test
    void readsAChunkedAnswer(@TempDir Path dir) throws Exception {
        DockerApiRuntime docker = client(
                dir,
                request -> "HTTP/1.1 200 OK\r\nTransfer-Encoding: chunked\r\n\r\n" + chunk("{\"State\":{\"Runn")
                        + chunk("ing\":false,\"ExitCode\":0}}") + "0\r\n\r\n");

        assertTrue(docker.exists("race-1"));
        assertFalse(docker.isRunning("race-1"));
    }

    private static final String RUNNING =
            "{\"State\":{\"Running\":true,\"Paused\":false,\"ExitCode\":0},\"Config\":{}}";

    private static final String PAUSED = "{\"State\":{\"Running\":true,\"Paused\":true,\"ExitCode\":0},\"Config\":{}}";

    @Test
    void stopsAndRemovesAContainerWithoutUnpausingARunningOne(@TempDir Path dir) throws Exception {
        DockerApiRuntime docker = client(
                dir,
                request -> request.startsWith("GET /containers/race-1/json") ? reply(200, RUNNING) : reply(204, ""));

        docker.stopAndRemove("race-1");

        assertEquals(
                List.of(
                        "GET /containers/race-1/json",
                        "POST /containers/race-1/stop?t=60",
                        "DELETE /containers/race-1?v=true"),
                requests);
    }

    @Test
    void aPausedContainerIsUnpausedBeforeItIsStopped(@TempDir Path dir) throws Exception {
        DockerApiRuntime docker = client(
                dir,
                request -> request.startsWith("GET /containers/race-1/json") ? reply(200, PAUSED) : reply(204, ""));

        docker.stopAndRemove("race-1");

        assertEquals(
                List.of(
                        "GET /containers/race-1/json",
                        "POST /containers/race-1/unpause",
                        "POST /containers/race-1/stop?t=60",
                        "DELETE /containers/race-1?v=true"),
                requests);
    }

    @Test
    void aContainerThatIsAlreadyGoneCountsAsStoppedAndRemoved(@TempDir Path dir) throws Exception {
        DockerApiRuntime docker = client(dir, request -> reply(404, "{\"message\":\"No such container: race-1\"}"));

        docker.stopAndRemove("race-1");

        assertEquals(List.of("GET /containers/race-1/json"), requests);
    }

    @Test
    void aContainerThatDisappearsWhileItIsStoppedCountsAsGone(@TempDir Path dir) throws Exception {
        DockerApiRuntime docker = client(
                dir,
                request -> request.startsWith("GET /containers/race-1/json")
                        ? reply(200, RUNNING)
                        : reply(404, "{\"message\":\"No such container: race-1\"}"));

        docker.stopAndRemove("race-1");

        assertEquals(List.of("GET /containers/race-1/json", "POST /containers/race-1/stop?t=60"), requests);
    }

    @Test
    void aContainerThatDisappearsBeforeItIsRemovedCountsAsRemoved(@TempDir Path dir) throws Exception {
        DockerApiRuntime docker = client(
                dir,
                request -> request.startsWith("GET /containers/race-1/json")
                        ? reply(200, RUNNING)
                        : request.startsWith("DELETE")
                                ? reply(404, "{\"message\":\"No such container: race-1\"}")
                                : reply(204, ""));

        docker.stopAndRemove("race-1");

        assertEquals(3, requests.size());
    }

    @Test
    void aFailedStopIsStillAnError(@TempDir Path dir) throws Exception {
        DockerApiRuntime docker = client(
                dir,
                request -> request.startsWith("GET /containers/race-1/json")
                        ? reply(200, RUNNING)
                        : request.startsWith("POST /containers/race-1/stop")
                                ? reply(500, "{\"message\":\"cannot stop\"}")
                                : reply(204, ""));

        IOException error = assertThrows(IOException.class, () -> docker.stopAndRemove("race-1"));
        assertTrue(error.getMessage().contains("cannot stop"));
    }

    @Test
    void statsAskForASingleSampleAndCompareItWithTheLastOne(@TempDir Path dir) throws Exception {
        java.util.concurrent.atomic.AtomicInteger calls = new java.util.concurrent.atomic.AtomicInteger();
        DockerApiRuntime docker = client(
                dir,
                request -> reply(
                        200,
                        calls.getAndIncrement() == 0
                                ? "{\"id\":\"abc\",\"cpu_stats\":{\"cpu_usage\":{\"total_usage\":1000},\"system_cpu_usage\":10000,"
                                        + "\"online_cpus\":2},\"precpu_stats\":{},\"memory_stats\":{}}"
                                : "{\"id\":\"abc\",\"cpu_stats\":{\"cpu_usage\":{\"total_usage\":2000},\"system_cpu_usage\":20000,"
                                        + "\"online_cpus\":2},\"precpu_stats\":{},\"memory_stats\":{}}"));

        ContainerStats first = docker.stats(List.of("race-1")).get("race-1");
        ContainerStats second = docker.stats(List.of("race-1")).get("race-1");

        assertEquals(0.0, first.cpuPercent());
        assertEquals(20.0, second.cpuPercent());
        assertEquals(
                List.of(
                        "GET /containers/race-1/stats?stream=false&one-shot=true",
                        "GET /containers/race-1/stats?stream=false&one-shot=true"),
                requests);
    }

    @Test
    void aRefusedPauseIsAnError(@TempDir Path dir) throws Exception {
        DockerApiRuntime docker = client(dir, request -> reply(409, "{\"message\":\"is not running\"}"));

        IOException error = assertThrows(IOException.class, () -> docker.pause("race-1"));
        assertTrue(error.getMessage().contains("is not running"));
    }

    private DockerApiRuntime client(Path dir, Function<String, String> answer) throws IOException {
        Path socket = dir.resolve("docker.sock");
        server = ServerSocketChannel.open(StandardProtocolFamily.UNIX);
        server.bind(UnixDomainSocketAddress.of(socket));
        Thread.ofVirtual().start(() -> {
            while (server.isOpen()) {
                try (SocketChannel connection = server.accept()) {
                    String request = readRequest(connection);
                    requests.add(request.substring(0, request.indexOf(" HTTP/1.1")));
                    connection.write(ByteBuffer.wrap(answer.apply(request).getBytes(StandardCharsets.UTF_8)));
                } catch (IOException e) {
                    return;
                }
            }
        });
        return new DockerApiRuntime(new DockerCliRuntime(List.of()), socket);
    }

    private static String readRequest(SocketChannel connection) throws IOException {
        StringBuilder text = new StringBuilder();
        ByteBuffer buffer = ByteBuffer.allocate(4096);
        while (!text.toString().contains("\r\n\r\n") && connection.read(buffer) > 0) {
            buffer.flip();
            text.append(StandardCharsets.UTF_8.decode(buffer));
            buffer.clear();
        }
        return text.toString();
    }

    private static String chunk(String text) {
        return Integer.toHexString(text.getBytes(StandardCharsets.UTF_8).length) + "\r\n" + text + "\r\n";
    }

    private static String reply(int status, String body) {
        return "HTTP/1.1 " + status + " X\r\nContent-Length: " + body.getBytes(StandardCharsets.UTF_8).length
                + "\r\n\r\n" + body;
    }
}
