// Generated from api/openapi.yaml by tools/sdk/generate.py. Do not edit.
package marmot.sdk.model;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import marmot.sdk.internal.Json;

public record Node(
        String node,
        String network,
        int servers,
        List<String> templates,
        Capacity capacity) {

    public static Node fromJson(Object source) {
        Map<String, Object> json = Json.object(source, "Node");
        return new Node(
                Json.string(json, "node", true),
                Json.string(json, "network", true),
                Json.integer(json, "servers", true),
                Json.list(json, "templates", false, value -> Json.asString(value, "templates")),
                Json.map(json, "capacity", false, Capacity::fromJson));
    }

    public Map<String, Object> toJson() {
        Map<String, Object> json = new LinkedHashMap<>();
        if (node != null) {
            json.put("node", node);
        }
        if (network != null) {
            json.put("network", network);
        }
        json.put("servers", servers);
        if (templates != null) {
            json.put("templates", templates);
        }
        if (capacity != null) {
            json.put("capacity", capacity.toJson());
        }
        return json;
    }
}
