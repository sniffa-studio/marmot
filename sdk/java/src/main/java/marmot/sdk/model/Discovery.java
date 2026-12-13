// Generated from api/openapi.yaml by tools/sdk/generate.py. Do not edit.
package marmot.sdk.model;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import marmot.sdk.internal.Json;

public record Discovery(
        String node,
        List<Discovered> servers) {

    public static Discovery fromJson(Object source) {
        Map<String, Object> json = Json.object(source, "Discovery");
        return new Discovery(
                Json.string(json, "node", true),
                Json.list(json, "servers", true, Discovered::fromJson));
    }

    public Map<String, Object> toJson() {
        Map<String, Object> json = new LinkedHashMap<>();
        if (node != null) {
            json.put("node", node);
        }
        if (servers != null) {
            json.put("servers", servers.stream().map(item -> item.toJson()).toList());
        }
        return json;
    }
}
