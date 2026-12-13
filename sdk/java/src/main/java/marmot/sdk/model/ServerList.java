// Generated from api/openapi.yaml by tools/sdk/generate.py. Do not edit.
package marmot.sdk.model;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import marmot.sdk.internal.Json;

public record ServerList(
        List<Server> servers) {

    public static ServerList fromJson(Object source) {
        Map<String, Object> json = Json.object(source, "ServerList");
        return new ServerList(
                Json.list(json, "servers", true, Server::fromJson));
    }

    public Map<String, Object> toJson() {
        Map<String, Object> json = new LinkedHashMap<>();
        if (servers != null) {
            json.put("servers", servers.stream().map(item -> item.toJson()).toList());
        }
        return json;
    }
}
