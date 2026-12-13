package marmot.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import marmot.application.port.backend.CommandSource;
import marmot.config.MarmotConfig;
import marmot.domain.command.PendingCommand;
import marmot.domain.status.ReportedStats;
import marmot.domain.status.RunState;
import marmot.local.ConfigSource;
import marmot.local.LocalBackend;
import marmot.local.ServerStore;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ApiServerTest {
    private static final String TOKEN = "correct-horse-battery-staple";
    private static final ObjectMapper JSON = new ObjectMapper();

    @TempDir
    Path dir;

    private final HttpClient http = HttpClient.newHttpClient();
    private final ExecutorService answers = Executors.newSingleThreadExecutor();
    private LocalBackend backend;
    private ApiServer api;

    @BeforeEach
    void start() throws Exception {
        Path file = dir.resolve("marmot.yml");
        Files.writeString(file, "servers:\n  lobby:\n    port: 25566\n");
        MarmotConfig config = MarmotConfig.load(file, name -> null);
        backend = new LocalBackend(
                ConfigSource.fixed(config),
                new ServerStore(dir.resolve("servers.json")),
                "0123456789abcdef0123456789abcdef".getBytes(StandardCharsets.UTF_8),
                Clock.systemUTC());
        backend.watchCommands("node-1", new CommandSource.CommandListener() {
            @Override
            public void onCommand(PendingCommand command) {
                answers.execute(() -> answer(command));
            }

            @Override
            public void onClosed(@Nullable Throwable error) {}
        });
        api = ApiServer.start(backend, () -> "marmot_up 1\n", TOKEN, "127.0.0.1", 0);
    }

    @AfterEach
    void stop() {
        api.close();
        answers.shutdownNow();
    }

    private void answer(PendingCommand command) {
        switch (command.type()) {
            case EXECUTE -> backend.completeCommand(command.id(), true, "ran " + command.commandText(), null);
            case CONSOLE_TAIL -> backend.completeCommand(
                    command.id(), true, "line one\nline two (" + command.args().get("lines") + ")", null);
            case RESTART -> backend.completeCommand(command.id(), false, "the server is meant to be stopped", null);
            default -> backend.completeCommand(command.id(), false, "unsupported command", null);
        }
    }

    @Test
    void healthAndTheDocumentNeedNoToken() throws Exception {
        assertThat(send("GET", "/healthz", null, null).body()).isEqualTo("ok");
        HttpResponse<String> spec = send("GET", "/v1/openapi.json", null, null);
        assertThat(spec.statusCode()).isEqualTo(200);
        assertThat(JSON.readTree(spec.body()).path("openapi").asText()).isEqualTo("3.1.0");
    }

    @Test
    void everythingElseNeedsTheRightToken() throws Exception {
        assertThat(send("GET", "/v1/servers", null, null).statusCode()).isEqualTo(401);
        assertThat(send("GET", "/v1/servers", null, "wrong").statusCode()).isEqualTo(401);
        assertThat(send("GET", "/metrics", null, null).statusCode()).isEqualTo(401);
        HttpResponse<String> denied = send("POST", "/v1/wake", "{\"server\":\"lobby\"}", null);
        assertThat(denied.statusCode()).isEqualTo(401);
        assertThat(denied.headers().firstValue("WWW-Authenticate")).contains("Bearer");
        assertThat(send("GET", "/v1/servers", null, TOKEN).statusCode()).isEqualTo(200);
        assertThat(send("GET", "/metrics", null, TOKEN).body()).contains("marmot_up 1");
    }

    @Test
    void listsCreatesChangesAndDeletesServers() throws Exception {
        JsonNode list = json(send("GET", "/v1/servers", null, TOKEN));
        assertThat(list.path("servers")).hasSize(1);
        assertThat(list.path("servers").get(0).path("name").asText()).isEqualTo("lobby");
        assertThat(list.path("servers").get(0).path("origin").asText()).isEqualTo("config");
        assertThat(list.path("servers").get(0).path("status").asText()).isEqualTo("starting");

        HttpResponse<String> created = send(
                "POST",
                "/v1/servers",
                "{\"name\":\"survival\",\"port\":25568,\"version\":\"1.21.11\",\"memoryMb\":4096}",
                TOKEN);
        assertThat(created.statusCode()).isEqualTo(201);
        JsonNode survival = JSON.readTree(created.body());
        assertThat(survival.path("origin").asText()).isEqualTo("api");
        assertThat(survival.path("rconPort").asInt()).isEqualTo(35568);
        assertThat(survival.path("memoryMb").asInt()).isEqualTo(4096);
        assertThat(survival.path("desiredState").asText()).isEqualTo("running");

        JsonNode stopped =
                json(send("PATCH", "/v1/servers/survival", "{\"state\":\"stopped\"}", TOKEN));
        assertThat(stopped.path("desiredState").asText()).isEqualTo("stopped");

        assertThat(send("DELETE", "/v1/servers/survival", null, TOKEN).statusCode()).isEqualTo(204);
        assertThat(send("GET", "/v1/servers/survival", null, TOKEN).statusCode()).isEqualTo(404);
    }

    @Test
    void sleepAfterCanBeChangedAndTurnedOff() throws Exception {
        send("POST", "/v1/servers", "{\"name\":\"skyblock\",\"port\":25570}", TOKEN);

        JsonNode sleepy = json(send("PATCH", "/v1/servers/skyblock", "{\"sleepAfter\":\"10m\"}", TOKEN));
        assertThat(sleepy.path("sleepAfterSeconds").asLong()).isEqualTo(600);

        JsonNode awake = json(send("PATCH", "/v1/servers/skyblock", "{\"sleepAfter\":\"off\"}", TOKEN));
        assertThat(awake.path("sleepAfterSeconds").asLong()).isZero();

        HttpResponse<String> wrong = send("PATCH", "/v1/servers/skyblock", "{\"sleepAfter\":\"soon\"}", TOKEN);
        assertThat(wrong.statusCode()).isEqualTo(400);
        assertThat(JSON.readTree(wrong.body()).path("error").asText()).contains("sleep-after");
    }

    @Test
    void badRequestsGetAReasonAsJson() throws Exception {
        HttpResponse<String> invalid = send("POST", "/v1/servers", "{\"name\":\"x\"}", TOKEN);
        assertThat(invalid.statusCode()).isEqualTo(400);
        assertThat(JSON.readTree(invalid.body()).path("error").asText()).contains("needs a port");

        assertThat(send("POST", "/v1/servers", "not json", TOKEN).statusCode()).isEqualTo(400);
        assertThat(send("POST", "/v1/servers", "{\"name\":\"x\",\"port\":1,\"prot\":2}", TOKEN).statusCode())
                .isEqualTo(400);
        assertThat(send("POST", "/v1/servers", "{\"name\":\"lobby\",\"port\":26000}", TOKEN).statusCode())
                .isEqualTo(409);
        assertThat(send("DELETE", "/v1/servers/lobby", null, TOKEN).statusCode()).isEqualTo(409);
        assertThat(send("PATCH", "/v1/servers/lobby", "{\"state\":\"paused\"}", TOKEN).statusCode())
                .isEqualTo(400);
        assertThat(send("GET", "/v1/servers/lobby/console?lines=0", null, TOKEN).statusCode()).isEqualTo(400);
        assertThat(json(send("GET", "/v1/nothing-here", null, TOKEN)).path("error").asText()).isEqualTo("not found");
    }

    @Test
    void runsCommandsAndReadsTheConsole() throws Exception {
        JsonNode ran = json(send("POST", "/v1/servers/lobby/command", "{\"command\":\"list\"}", TOKEN));
        assertThat(ran.path("success").asBoolean()).isTrue();
        assertThat(ran.path("output").asText()).isEqualTo("ran list");

        JsonNode console = json(send("GET", "/v1/servers/lobby/console?lines=50", null, TOKEN));
        assertThat(console.path("lines")).hasSize(2);
        assertThat(console.path("lines").get(1).asText()).isEqualTo("line two (50)");

        HttpResponse<String> restart = send("POST", "/v1/servers/lobby/restart", null, TOKEN);
        assertThat(restart.statusCode()).isEqualTo(409);
        assertThat(JSON.readTree(restart.body()).path("success").asBoolean()).isFalse();

        assertThat(send("POST", "/v1/servers/nope/command", "{\"command\":\"list\"}", TOKEN).statusCode())
                .isEqualTo(404);
        assertThat(send("POST", "/v1/servers/lobby/command", "{}", TOKEN).statusCode()).isEqualTo(400);
    }

    @Test
    void wakeTakesTheVelocityBodyAndStartsAStoppedServer() throws Exception {
        send("PATCH", "/v1/servers/lobby", "{\"state\":\"stopped\"}", TOKEN);
        String body = "{\"server\":\"lobby\",\"player\":\"Notch\",\"uuid\":\"069a79f4-44e9-4726-a5be-fca90e38aaf5\"}";

        HttpResponse<String> woken = send("POST", "/v1/wake", body, TOKEN);
        assertThat(woken.statusCode()).isEqualTo(202);
        assertThat(JSON.readTree(woken.body()).path("starting").asBoolean()).isTrue();

        HttpResponse<String> again = send("POST", "/v1/wake", body, TOKEN);
        assertThat(again.statusCode()).isEqualTo(200);
        assertThat(JSON.readTree(again.body()).path("starting").asBoolean()).isFalse();

        assertThat(send("POST", "/v1/wake", "{\"server\":\"nope\"}", TOKEN).statusCode()).isEqualTo(404);
    }

    @Test
    void showsReportedStatusAndStats() throws Exception {
        backend.reportStatus("lobby", RunState.RUNNING, null, new ReportedStats(7.5, 800, 2048, 2, 20));

        JsonNode lobby = json(send("GET", "/v1/servers/lobby", null, TOKEN));

        assertThat(lobby.path("status").asText()).isEqualTo("running");
        assertThat(lobby.path("players").path("online").asInt()).isEqualTo(2);
        assertThat(lobby.path("cpuPercent").asDouble()).isEqualTo(7.5);
        assertThat(lobby.path("reportedAt").asText()).isNotBlank();
    }

    @Test
    void discoveryTellsAProxyWhereEachServerIs() throws Exception {
        backend.reportStatus("lobby", RunState.RUNNING, null, new ReportedStats(1, 1, 1, 3, 20));
        send("POST", "/v1/servers", "{\"name\":\"game-1\",\"port\":25600,\"state\":\"asleep\"}", TOKEN);

        JsonNode discovery = json(send("GET", "/v1/discovery", null, TOKEN));

        assertThat(discovery.path("node").asText()).isEqualTo("node-1");
        JsonNode lobby = discovery.path("servers").get(0);
        assertThat(lobby.path("name").asText()).isEqualTo("lobby");
        assertThat(lobby.path("state").asText()).isEqualTo("running");
        assertThat(lobby.path("ready").asBoolean()).isTrue();
        assertThat(lobby.path("players").asInt()).isEqualTo(3);
        assertThat(lobby.path("address").asText()).isEqualTo("lobby:25565");
        assertThat(lobby.path("hostAddress").asText()).isEqualTo("127.0.0.1:25566");
        JsonNode game = discovery.path("servers").get(1);
        assertThat(game.path("state").asText()).isEqualTo("asleep");
        assertThat(game.path("ready").asBoolean()).isFalse();
        assertThat(send("GET", "/v1/discovery", null, null).statusCode()).isEqualTo(401);
    }

    @Test
    void anAsleepServerShowsItAndWakesUp() throws Exception {
        send("PATCH", "/v1/servers/lobby", "{\"state\":\"asleep\"}", TOKEN);
        assertThat(json(send("GET", "/v1/servers/lobby", null, TOKEN)).path("desiredState").asText())
                .isEqualTo("asleep");

        assertThat(send("POST", "/v1/wake", "{\"server\":\"lobby\"}", TOKEN).statusCode()).isEqualTo(202);

        assertThat(json(send("GET", "/v1/servers/lobby", null, TOKEN)).path("desiredState").asText())
                .isEqualTo("running");
        assertThat(send("PATCH", "/v1/servers/lobby", "{\"state\":\"dozing\"}", TOKEN).statusCode())
                .isEqualTo(400);
    }

    @Test
    void theNodeIsDescribed() throws Exception {
        JsonNode node = json(send("GET", "/v1/node", null, TOKEN));

        assertThat(node.path("node").asText()).isEqualTo("node-1");
        assertThat(node.path("network").asText()).isEqualTo("marmot");
        assertThat(node.path("servers").asInt()).isEqualTo(1);
    }

    private JsonNode json(HttpResponse<String> response) throws Exception {
        return JSON.readTree(response.body());
    }

    private HttpResponse<String> send(String method, String path, @Nullable String body, @Nullable String token)
            throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + api.port() + path))
                .method(method, body == null
                        ? HttpRequest.BodyPublishers.noBody()
                        : HttpRequest.BodyPublishers.ofString(body));
        if (body != null) {
            request.header("Content-Type", "application/json");
        }
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }
}
