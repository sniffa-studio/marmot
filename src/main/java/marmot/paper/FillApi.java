package marmot.paper;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Set;
import marmot.common.resilience.Backoff;
import marmot.common.resilience.CircuitBreaker;
import marmot.common.resilience.CircuitOpenException;
import marmot.common.resilience.Retry;

public final class FillApi implements PaperJars.Source {

    private static final URI BASE = URI.create("https://fill.papermc.io/v3/projects/paper/");

    private static final String USER_AGENT = "marmot (minecraft server manager)";

    private static final Set<String> RELEASED = Set.of("STABLE", "RECOMMENDED");

    private static final int VERSIONS_TO_TRY = 5;

    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(20);

    private static final Duration DOWNLOAD_TIMEOUT = Duration.ofMinutes(3);

    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    private final ObjectMapper json = new ObjectMapper();

    private final Retry retry = Retry.builder()
            .attempts(4)
            .backoff(Backoff.exponential(Duration.ofSeconds(1), Duration.ofSeconds(10)))
            .retryOn(IOException.class)
            .build();

    private final CircuitBreaker breaker = new CircuitBreaker(5, Duration.ofMinutes(1));

    @Override
    public PaperJars.Build latest(String version) throws IOException, InterruptedException {
        if (!PaperJars.LATEST.equals(version)) {
            return build(version, get("versions/" + version + "/builds/latest"));
        }
        JsonNode versions = get("versions").path("versions");
        for (int i = 0; i < Math.min(versions.size(), VERSIONS_TO_TRY); i++) {
            JsonNode entry = versions.get(i);
            String id = entry.path("version").path("id").asText("");
            if (id.isBlank() || entry.path("builds").isEmpty()) {
                continue;
            }
            JsonNode latest = get("versions/" + id + "/builds/latest");
            if (RELEASED.contains(latest.path("channel").asText(""))) {
                return build(id, latest);
            }
        }
        throw new IOException("PaperMC lists no released build in its newest versions");
    }

    @Override
    public void download(PaperJars.Build build, Path target) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(URI.create(build.url()))
                .header("User-Agent", USER_AGENT)
                .timeout(DOWNLOAD_TIMEOUT)
                .build();
        HttpResponse<Path> response = send(request, HttpResponse.BodyHandlers.ofFile(target));
        if (response.statusCode() != 200) {
            throw new IOException("downloading " + build.fileName() + " answered " + response.statusCode());
        }
    }

    private JsonNode get(String path) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(BASE.resolve(path))
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json")
                .timeout(REQUEST_TIMEOUT)
                .build();
        HttpResponse<String> response = send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) {
            throw new IOException("PaperMC answered " + response.statusCode() + " for " + path);
        }
        return json.readTree(response.body());
    }

    private <T> HttpResponse<T> send(HttpRequest request, HttpResponse.BodyHandler<T> body)
            throws IOException, InterruptedException {
        try {
            return retry.call(() -> attempt(request, body));
        } catch (CircuitOpenException open) {
            throw new IOException("PaperMC kept failing, pausing requests for a minute", open);
        }
    }

    private <T> HttpResponse<T> attempt(HttpRequest request, HttpResponse.BodyHandler<T> body)
            throws IOException, InterruptedException {
        try {
            return breaker.call(() -> {
                HttpResponse<T> response = http.send(request, body);
                if (busy(response)) {
                    throw new IOException("PaperMC is busy and answered " + response.statusCode());
                }
                return response;
            });
        } catch (IOException | InterruptedException | RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException(e);
        }
    }

    private static boolean busy(HttpResponse<?> response) {
        return response.statusCode() == 429 || response.statusCode() >= 500;
    }

    private static PaperJars.Build build(String version, JsonNode build) throws IOException {
        JsonNode download = build.path("downloads").path("server:default");
        String url = download.path("url").asText("");
        String name = download.path("name").asText("");
        if (url.isBlank() || name.isBlank()) {
            throw new IOException("PaperMC has no server download for " + version);
        }
        return new PaperJars.Build(
                version,
                build.path("id").asInt(),
                name,
                url,
                download.path("checksums").path("sha256").asText(""));
    }
}
