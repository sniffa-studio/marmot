package marmot.velocity;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

public final class MarmotClient {
    private static final Duration TIMEOUT = Duration.ofSeconds(5);

    public enum WakeAnswer {
        STARTING,
        RUNNING,
        UNKNOWN_SERVER,
        REFUSED
    }

    private final URI base;
    private final @Nullable String token;
    private final HttpClient http;
    private final Gson gson = new Gson();

    public MarmotClient(URI base, @Nullable String token) {
        this.base = base;
        this.token = token;
        this.http = HttpClient.newBuilder().connectTimeout(TIMEOUT).build();
    }

    public List<Discovered> discovery() throws IOException, InterruptedException {
        HttpResponse<String> response = http.send(request("/v1/discovery").GET().build(),
                HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) {
            throw new IOException("marmot answered " + response.statusCode() + " to the discovery");
        }
        return parseDiscovery(response.body());
    }

    public WakeAnswer wake(String server, String player, UUID uuid) throws IOException, InterruptedException {
        JsonObject body = new JsonObject();
        body.addProperty("server", server);
        body.addProperty("player", player);
        body.addProperty("uuid", uuid.toString());
        HttpResponse<String> response = http.send(
                request("/v1/wake")
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(gson.toJson(body)))
                        .build(),
                HttpResponse.BodyHandlers.ofString());
        return switch (response.statusCode()) {
            case 202 -> WakeAnswer.STARTING;
            case 404 -> WakeAnswer.UNKNOWN_SERVER;
            default -> response.statusCode() / 100 == 2 ? WakeAnswer.RUNNING : WakeAnswer.REFUSED;
        };
    }

    static List<Discovered> parseDiscovery(String json) {
        JsonElement root = JsonParser.parseString(json);
        JsonArray servers = root.getAsJsonObject().getAsJsonArray("servers");
        List<Discovered> result = new ArrayList<>();
        if (servers == null) {
            return result;
        }
        for (JsonElement element : servers) {
            JsonObject server = element.getAsJsonObject();
            result.add(new Discovered(
                    text(server, "name", ""),
                    server.has("group") && !server.get("group").isJsonNull() ? server.get("group").getAsString() : null,
                    text(server, "state", "stopped"),
                    server.has("ready") && server.get("ready").getAsBoolean(),
                    server.has("proxy") && server.get("proxy").getAsBoolean(),
                    number(server, "players"),
                    number(server, "maxPlayers"),
                    text(server, "address", ""),
                    text(server, "hostAddress", "")));
        }
        return result.stream().filter(server -> !server.name().isEmpty()).toList();
    }

    private HttpRequest.Builder request(String path) {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(base + path)).timeout(TIMEOUT);
        if (token != null) {
            builder.header("Authorization", "Bearer " + token);
        }
        return builder;
    }

    private static String text(JsonObject object, String key, String fallback) {
        JsonElement value = object.get(key);
        return value == null || value.isJsonNull() ? fallback : value.getAsString();
    }

    private static int number(JsonObject object, String key) {
        JsonElement value = object.get(key);
        return value == null || value.isJsonNull() ? 0 : value.getAsInt();
    }
}
