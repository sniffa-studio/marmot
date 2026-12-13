// Generated from api/openapi.yaml by tools/sdk/generate.py. Do not edit.
package marmot.sdk.model;

import java.util.LinkedHashMap;
import java.util.Map;
import marmot.sdk.internal.Json;

public record Woken(
        String server,
        boolean starting) {

    public static Woken fromJson(Object source) {
        Map<String, Object> json = Json.object(source, "Woken");
        return new Woken(
                Json.string(json, "server", true),
                Json.bool(json, "starting", true));
    }

    public Map<String, Object> toJson() {
        Map<String, Object> json = new LinkedHashMap<>();
        if (server != null) {
            json.put("server", server);
        }
        json.put("starting", starting);
        return json;
    }
}
