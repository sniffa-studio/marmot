package marmot.sdk.internal;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.Set;
import java.util.StringJoiner;
import marmot.sdk.MarmotException;

public final class Transport {
    public record Response(int status, Object body) {}

    private final HttpClient http;
    private final String baseUrl;
    private final String token;
    private final Duration timeout;

    public Transport(HttpClient http, String baseUrl, String token, Duration timeout) {
        this.http = http;
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        this.token = token;
        this.timeout = timeout;
    }

    public Response send(String method, String path, Map<String, Object> query, Object body, Set<Integer> expected) {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(baseUrl + path + query(query)))
                .timeout(timeout)
                .header("Accept", "application/json")
                .header("User-Agent", "marmot-sdk-java");
        if (token != null && !token.isEmpty()) {
            request.header("Authorization", "Bearer " + token);
        }
        if (body == null) {
            request.method(method, HttpRequest.BodyPublishers.noBody());
        } else {
            request.header("Content-Type", "application/json");
            request.method(method, HttpRequest.BodyPublishers.ofString(Json.write(body), StandardCharsets.UTF_8));
        }
        HttpResponse<String> response;
        try {
            response = http.send(request.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new MarmotException(0, "could not reach Marmot at " + baseUrl + ": " + e.getMessage(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new MarmotException(0, "interrupted while waiting for Marmot", e);
        }
        Object parsed = parse(response);
        if (expected.contains(response.statusCode())) {
            return new Response(response.statusCode(), parsed);
        }
        throw MarmotException.of(response.statusCode(), problem(parsed, response));
    }

    private static Object parse(HttpResponse<String> response) {
        String text = response.body();
        if (text == null || text.isEmpty()) {
            return null;
        }
        boolean json = response.headers().firstValue("Content-Type").orElse("").contains("json");
        if (!json) {
            return text;
        }
        return Json.parse(text);
    }

    private static String problem(Object parsed, HttpResponse<String> response) {
        if (parsed instanceof Map<?, ?> map && map.get("error") instanceof String error) {
            return error;
        }
        if (parsed instanceof Map<?, ?> map && map.get("output") instanceof String output) {
            return output;
        }
        return "HTTP " + response.statusCode();
    }

    private static String query(Map<String, Object> query) {
        if (query.isEmpty()) {
            return "";
        }
        StringJoiner joined = new StringJoiner("&", "?", "");
        query.forEach((key, value) -> joined.add(Json.path(key) + "=" + Json.path(String.valueOf(value))));
        return joined.toString();
    }
}
