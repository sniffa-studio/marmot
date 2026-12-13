package marmot.adapter.docker.runtime;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import marmot.adapter.docker.http.UnixHttp;
import marmot.adapter.docker.json.DockerApiJson;
import marmot.application.port.runtime.ContainerRuntime;
import marmot.domain.container.ContainerSnapshot;
import marmot.domain.container.ContainerSpec;
import marmot.domain.container.ContainerStats;

public final class DockerApiRuntime implements ContainerRuntime {
    public static final Path DEFAULT_SOCKET = Path.of("/var/run/docker.sock");

    private static final Logger LOGGER = LoggerFactory.getLogger(DockerApiRuntime.class);
    private static final Duration CALL_TIMEOUT = Duration.ofSeconds(30);
    private static final Duration STATS_TIMEOUT = Duration.ofSeconds(15);
    private static final Duration STOP_TIMEOUT = Duration.ofSeconds(DockerCliRuntime.STOP_TIMEOUT_SECONDS + 30L);

    private final DockerCliRuntime cli;
    private final UnixHttp http;
    private final Map<String, DockerApiJson.CpuSample> cpuSamples = new ConcurrentHashMap<>();
    private volatile boolean warned;

    public DockerApiRuntime(DockerCliRuntime cli, Path socket) {
        this(cli, new UnixHttp(socket));
    }

    DockerApiRuntime(DockerCliRuntime cli, UnixHttp http) {
        this.cli = cli;
        this.http = http;
    }

    @Override
    public Map<String, ContainerSnapshot> inspectAll(List<String> containerNames)
            throws IOException, InterruptedException {
        if (!usable()) {
            return cli.inspectAll(containerNames);
        }
        Map<String, ContainerSnapshot> answer = new HashMap<>();
        for (String name : containerNames) {
            answer.put(name, inspect(name));
        }
        return answer;
    }

    @Override
    public boolean isRunning(String containerName) throws IOException, InterruptedException {
        return usable() ? inspect(containerName).running() : cli.isRunning(containerName);
    }

    @Override
    public boolean exists(String containerName) throws IOException, InterruptedException {
        return usable() ? inspect(containerName).exists() : cli.exists(containerName);
    }

    @Override
    public List<String> specContainers() throws IOException, InterruptedException {
        return cli.specContainers();
    }

    @Override
    public void run(ContainerSpec spec) throws IOException, InterruptedException {
        cli.run(spec);
    }

    @Override
    public void ensureImage(String image) throws IOException, InterruptedException {
        cli.ensureImage(image);
    }

    @Override
    public void stopAndRemove(String containerName) throws IOException, InterruptedException {
        if (!usable()) {
            cli.stopAndRemove(containerName);
            return;
        }
        ContainerSnapshot snapshot = inspect(containerName);
        if (!snapshot.exists()) {
            LOGGER.debug("{} is already gone", containerName);
            return;
        }
        if (snapshot.paused()) {
            http.send("POST", container(containerName) + "/unpause", CALL_TIMEOUT);
        }
        UnixHttp.Response stopped = http.send(
                "POST", container(containerName) + "/stop?t=" + DockerCliRuntime.STOP_TIMEOUT_SECONDS, STOP_TIMEOUT);
        if (stopped.status() == 404) {
            LOGGER.debug("{} is already gone", containerName);
            return;
        }
        expect(stopped, "stop", containerName, 204, 304);
        expect(
                http.send("DELETE", container(containerName) + "?v=true", CALL_TIMEOUT),
                "remove",
                containerName,
                204,
                404);
    }

    @Override
    public void pause(String containerName) throws IOException, InterruptedException {
        if (!usable()) {
            cli.pause(containerName);
            return;
        }
        expect(http.send("POST", container(containerName) + "/pause", CALL_TIMEOUT), "pause", containerName, 204);
    }

    @Override
    public void unpause(String containerName) throws IOException, InterruptedException {
        if (!usable()) {
            cli.unpause(containerName);
            return;
        }
        expect(http.send("POST", container(containerName) + "/unpause", CALL_TIMEOUT), "unpause", containerName, 204);
    }

    public void pruneImages() {
        cli.pruneImages();
    }

    @Override
    public String logs(String containerName, int tailLines) throws IOException, InterruptedException {
        if (!usable()) {
            return cli.logs(containerName, tailLines);
        }
        UnixHttp.Response response = http.send(
                "GET",
                container(containerName) + "/logs?stdout=true&stderr=true&tail=" + Math.max(0, tailLines),
                CALL_TIMEOUT);
        expect(response, "read the logs of", containerName, 200);
        return DockerApiJson.logText(response.body());
    }

    @Override
    public ContainerStats stats(String containerName) throws IOException, InterruptedException {
        if (!usable()) {
            return cli.stats(containerName);
        }
        UnixHttp.Response response =
                http.send("GET", container(containerName) + "/stats?stream=false&one-shot=true", STATS_TIMEOUT);
        expect(response, "read the stats of", containerName, 200);
        String text = response.text();
        ContainerStats[] read = new ContainerStats[1];
        try {
            cpuSamples.compute(containerName, (name, last) -> {
                DockerApiJson.StatsReading reading = parseStats(text, last);
                read[0] = reading.stats();
                return reading.cpu();
            });
        } catch (UncheckedIOException e) {
            throw e.getCause();
        }
        return read[0];
    }

    private static DockerApiJson.StatsReading parseStats(String text, DockerApiJson.CpuSample last) {
        try {
            return DockerApiJson.stats(text, last);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public Map<String, ContainerStats> stats(List<String> containerNames) throws IOException, InterruptedException {
        if (containerNames.isEmpty()) {
            return Map.of();
        }
        if (!usable()) {
            return cli.stats(containerNames);
        }
        Map<String, ContainerStats> byName = new LinkedHashMap<>();
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            Map<String, Future<ContainerStats>> pending = new LinkedHashMap<>();
            for (String name : containerNames) {
                pending.put(name, pool.submit(() -> stats(name)));
            }
            for (Map.Entry<String, Future<ContainerStats>> entry : pending.entrySet()) {
                try {
                    byName.put(entry.getKey(), entry.getValue().get());
                } catch (ExecutionException e) {
                    LOGGER.debug("no stats for {}", entry.getKey(), e.getCause());
                }
            }
        }
        cpuSamples.keySet().retainAll(containerNames);
        return byName;
    }

    private ContainerSnapshot inspect(String containerName) throws IOException {
        UnixHttp.Response response = http.send("GET", container(containerName) + "/json", CALL_TIMEOUT);
        if (response.status() == 404) {
            return ContainerSnapshot.MISSING;
        }
        expect(response, "inspect", containerName, 200);
        return DockerApiJson.snapshot(response.text());
    }

    private boolean usable() {
        if (http.available()) {
            return true;
        }
        if (!warned) {
            warned = true;
            LOGGER.warn("the docker socket is not there, using the docker command instead");
        }
        return false;
    }

    private static String container(String name) {
        return "/containers/" + URLEncoder.encode(name, StandardCharsets.UTF_8);
    }

    private static void expect(UnixHttp.Response response, String action, String containerName, int... allowed)
            throws IOException {
        for (int status : allowed) {
            if (response.status() == status) {
                return;
            }
        }
        String detail = response.text().trim();
        throw new IOException("docker could not " + action + " " + containerName + " (HTTP " + response.status()
                + (detail.isEmpty() ? ")" : "): " + detail));
    }
}
