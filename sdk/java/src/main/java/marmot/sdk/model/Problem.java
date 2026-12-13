// Generated from api/openapi.yaml by tools/sdk/generate.py. Do not edit.
package marmot.sdk.model;

import java.util.LinkedHashMap;
import java.util.Map;
import marmot.sdk.internal.Json;

public record Problem(
        String error) {

    public static Problem fromJson(Object source) {
        Map<String, Object> json = Json.object(source, "Problem");
        return new Problem(
                Json.string(json, "error", true));
    }

    public Map<String, Object> toJson() {
        Map<String, Object> json = new LinkedHashMap<>();
        if (error != null) {
            json.put("error", error);
        }
        return json;
    }
}
