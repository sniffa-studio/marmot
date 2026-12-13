// Generated from api/openapi.yaml by tools/sdk/generate.py. Do not edit.
package marmot.sdk.model;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import marmot.sdk.internal.Json;

public record Server(
        String name,
        ServerOrigin origin,
        String image,
        String type,
        String version,
        int port,
        int rconPort,
        int memoryMb,
        Map<String, String> env,
        State desiredState,
        ServerStatus status,
        String message,
        String template,
        boolean proxy,
        boolean exposed,
        Double cpuPercent,
        Long memoryUsedMb,
        Players players,
        long sleepAfterSeconds,
        Instant reportedAt) {

    public static Server fromJson(Object source) {
        Map<String, Object> json = Json.object(source, "Server");
        return new Server(
                Json.string(json, "name", true),
                Json.map(json, "origin", true, value -> ServerOrigin.fromJson(Json.asString(value, "origin"))),
                Json.string(json, "image", true),
                Json.string(json, "type", true),
                Json.string(json, "version", true),
                Json.integer(json, "port", true),
                Json.integer(json, "rconPort", true),
                Json.integer(json, "memoryMb", true),
                Json.stringMap(json, "env", true),
                Json.map(json, "desiredState", true, value -> State.fromJson(Json.asString(value, "desiredState"))),
                Json.map(json, "status", true, value -> ServerStatus.fromJson(Json.asString(value, "status"))),
                Json.string(json, "message", false),
                Json.string(json, "template", false),
                Json.bool(json, "proxy", true),
                Json.bool(json, "exposed", true),
                Json.number(json, "cpuPercent", false),
                Json.longValue(json, "memoryUsedMb", false),
                Json.map(json, "players", false, Players::fromJson),
                Json.longValue(json, "sleepAfterSeconds", true),
                Json.instant(json, "reportedAt", false));
    }

    public Map<String, Object> toJson() {
        Map<String, Object> json = new LinkedHashMap<>();
        if (name != null) {
            json.put("name", name);
        }
        if (origin != null) {
            json.put("origin", origin.value());
        }
        if (image != null) {
            json.put("image", image);
        }
        if (type != null) {
            json.put("type", type);
        }
        if (version != null) {
            json.put("version", version);
        }
        json.put("port", port);
        json.put("rconPort", rconPort);
        json.put("memoryMb", memoryMb);
        if (env != null) {
            json.put("env", env);
        }
        if (desiredState != null) {
            json.put("desiredState", desiredState.value());
        }
        if (status != null) {
            json.put("status", status.value());
        }
        if (message != null) {
            json.put("message", message);
        }
        if (template != null) {
            json.put("template", template);
        }
        json.put("proxy", proxy);
        json.put("exposed", exposed);
        if (cpuPercent != null) {
            json.put("cpuPercent", cpuPercent);
        }
        if (memoryUsedMb != null) {
            json.put("memoryUsedMb", memoryUsedMb);
        }
        if (players != null) {
            json.put("players", players.toJson());
        }
        json.put("sleepAfterSeconds", sleepAfterSeconds);
        if (reportedAt != null) {
            json.put("reportedAt", reportedAt.toString());
        }
        return json;
    }
}
