// Generated from api/openapi.yaml by tools/sdk/generate.py. Do not edit.
package marmot.sdk.model;

import java.util.LinkedHashMap;
import java.util.Map;
import marmot.sdk.internal.Json;

public record Capacity(
        Long freeDiskMb,
        Long totalDiskMb,
        Long availableMemoryMb,
        Long totalMemoryMb,
        Double cpuPercent) {

    public static Capacity fromJson(Object source) {
        Map<String, Object> json = Json.object(source, "Capacity");
        return new Capacity(
                Json.longValue(json, "freeDiskMb", false),
                Json.longValue(json, "totalDiskMb", false),
                Json.longValue(json, "availableMemoryMb", false),
                Json.longValue(json, "totalMemoryMb", false),
                Json.number(json, "cpuPercent", false));
    }

    public Map<String, Object> toJson() {
        Map<String, Object> json = new LinkedHashMap<>();
        if (freeDiskMb != null) {
            json.put("freeDiskMb", freeDiskMb);
        }
        if (totalDiskMb != null) {
            json.put("totalDiskMb", totalDiskMb);
        }
        if (availableMemoryMb != null) {
            json.put("availableMemoryMb", availableMemoryMb);
        }
        if (totalMemoryMb != null) {
            json.put("totalMemoryMb", totalMemoryMb);
        }
        if (cpuPercent != null) {
            json.put("cpuPercent", cpuPercent);
        }
        return json;
    }
}
