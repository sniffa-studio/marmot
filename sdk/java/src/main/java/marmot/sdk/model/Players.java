// Generated from api/openapi.yaml by tools/sdk/generate.py. Do not edit.
package marmot.sdk.model;

import java.util.LinkedHashMap;
import java.util.Map;
import marmot.sdk.internal.Json;

public record Players(
        int online,
        int max) {

    public static Players fromJson(Object source) {
        Map<String, Object> json = Json.object(source, "Players");
        return new Players(
                Json.integer(json, "online", true),
                Json.integer(json, "max", true));
    }

    public Map<String, Object> toJson() {
        Map<String, Object> json = new LinkedHashMap<>();
        json.put("online", online);
        json.put("max", max);
        return json;
    }
}
