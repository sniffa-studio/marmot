// Generated from api/openapi.yaml by tools/sdk/generate.py. Do not edit.
package marmot.sdk.model;

import java.util.LinkedHashMap;
import java.util.Map;
import marmot.sdk.internal.Json;

public record CommandResult(
        boolean success,
        String output) {

    public static CommandResult fromJson(Object source) {
        Map<String, Object> json = Json.object(source, "CommandResult");
        return new CommandResult(
                Json.bool(json, "success", true),
                Json.string(json, "output", true));
    }

    public Map<String, Object> toJson() {
        Map<String, Object> json = new LinkedHashMap<>();
        json.put("success", success);
        if (output != null) {
            json.put("output", output);
        }
        return json;
    }
}
