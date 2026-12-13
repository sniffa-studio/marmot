// Generated from api/openapi.yaml by tools/sdk/generate.py. Do not edit.
package marmot.sdk.model;

import java.util.LinkedHashMap;
import java.util.Map;
import marmot.sdk.internal.Json;

public record Discovered(
        String name,
        String group,
        DiscoveredState state,
        boolean ready,
        boolean proxy,
        int players,
        int maxPlayers,
        String address,
        String hostAddress) {

    public static Discovered fromJson(Object source) {
        Map<String, Object> json = Json.object(source, "Discovered");
        return new Discovered(
                Json.string(json, "name", true),
                Json.string(json, "group", false),
                Json.map(json, "state", true, value -> DiscoveredState.fromJson(Json.asString(value, "state"))),
                Json.bool(json, "ready", true),
                Json.bool(json, "proxy", true),
                Json.integer(json, "players", true),
                Json.integer(json, "maxPlayers", true),
                Json.string(json, "address", true),
                Json.string(json, "hostAddress", true));
    }

    public Map<String, Object> toJson() {
        Map<String, Object> json = new LinkedHashMap<>();
        if (name != null) {
            json.put("name", name);
        }
        if (group != null) {
            json.put("group", group);
        }
        if (state != null) {
            json.put("state", state.value());
        }
        json.put("ready", ready);
        json.put("proxy", proxy);
        json.put("players", players);
        json.put("maxPlayers", maxPlayers);
        if (address != null) {
            json.put("address", address);
        }
        if (hostAddress != null) {
            json.put("hostAddress", hostAddress);
        }
        return json;
    }
}
