// Generated from api/openapi.yaml by tools/sdk/generate.py. Do not edit.
package marmot.sdk.model;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import marmot.sdk.internal.Json;

public record Console(
        List<String> lines) {

    public static Console fromJson(Object source) {
        Map<String, Object> json = Json.object(source, "Console");
        return new Console(
                Json.list(json, "lines", true, value -> Json.asString(value, "lines")));
    }

    public Map<String, Object> toJson() {
        Map<String, Object> json = new LinkedHashMap<>();
        if (lines != null) {
            json.put("lines", lines);
        }
        return json;
    }
}
