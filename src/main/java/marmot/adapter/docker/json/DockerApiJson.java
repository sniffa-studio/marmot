package marmot.adapter.docker.json;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import marmot.adapter.docker.run.RunCommand;
import marmot.domain.container.ContainerSnapshot;
import marmot.domain.container.ContainerStats;

public final class DockerApiJson {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final double BYTES_PER_MB = 1024.0 * 1024.0;

    private DockerApiJson() {}

    public static ContainerSnapshot snapshot(String inspectJson) throws IOException {
        JsonNode root = JSON.readTree(inspectJson);
        JsonNode state = root.path("State");
        JsonNode label = root.path("Config").path("Labels").path(RunCommand.SPEC_LABEL);
        return new ContainerSnapshot(
                true,
                state.path("Running").asBoolean(false),
                root.path("RestartCount").asInt(0),
                label.isMissingNode() || label.isNull() ? null : label.asText(),
                state.has("ExitCode") ? state.path("ExitCode").asInt(-1) : -1,
                state.path("Paused").asBoolean(false),
                DockerOutput.parseFinishedAt(state.path("FinishedAt").asText("")));
    }

    public record CpuSample(String id, double totalUsage, double systemUsage, double percent) {}

    public record StatsReading(ContainerStats stats, CpuSample cpu) {}

    public static ContainerStats stats(String statsJson) throws IOException {
        return stats(statsJson, null).stats();
    }

    public static StatsReading stats(String statsJson, CpuSample last) throws IOException {
        JsonNode root = JSON.readTree(statsJson);
        JsonNode cpu = root.path("cpu_stats");
        String id = root.path("id").asText("");
        double totalUsage = cpu.path("cpu_usage").path("total_usage").asDouble(0);
        double systemUsage = cpu.path("system_cpu_usage").asDouble(0);
        int cpus = cpu.path("online_cpus").asInt(0);
        if (cpus <= 0) {
            cpus = Math.max(1, cpu.path("cpu_usage").path("percpu_usage").size());
        }
        boolean sameContainer = last != null && last.id().equals(id);
        JsonNode previous = root.path("precpu_stats");
        double percent;
        if (previous.path("system_cpu_usage").asDouble(0) > 0) {
            percent = cpuPercent(
                    totalUsage - previous.path("cpu_usage").path("total_usage").asDouble(0),
                    systemUsage - previous.path("system_cpu_usage").asDouble(0),
                    cpus);
        } else if (sameContainer && systemUsage > last.systemUsage()) {
            percent = cpuPercent(totalUsage - last.totalUsage(), systemUsage - last.systemUsage(), cpus);
        } else if (sameContainer) {
            percent = last.percent();
        } else {
            percent = 0.0;
        }
        CpuSample sample = sameContainer && systemUsage <= last.systemUsage()
                ? last
                : new CpuSample(id, totalUsage, systemUsage, percent);

        JsonNode memory = root.path("memory_stats");
        long usage = memory.path("usage").asLong(0);
        JsonNode details = memory.path("stats");
        long inactive = details.has("inactive_file")
                ? details.path("inactive_file").asLong(0)
                : details.path("total_inactive_file").asLong(0);
        long used = inactive > 0 && inactive < usage ? usage - inactive : usage;
        long limit = memory.path("limit").asLong(0);
        return new StatsReading(
                new ContainerStats(
                        Math.round(percent * 100.0) / 100.0,
                        Math.round(used / BYTES_PER_MB),
                        Math.round(limit / BYTES_PER_MB)),
                sample);
    }

    private static double cpuPercent(double cpuDelta, double systemDelta, int cpus) {
        return cpuDelta > 0 && systemDelta > 0 ? cpuDelta / systemDelta * cpus * 100.0 : 0.0;
    }

    public static String logText(byte[] body) {
        if (!multiplexed(body)) {
            return new String(body, StandardCharsets.UTF_8);
        }
        ByteArrayOutputStream text = new ByteArrayOutputStream();
        int position = 0;
        while (position + 8 <= body.length) {
            int size = ((body[position + 4] & 0xff) << 24)
                    | ((body[position + 5] & 0xff) << 16)
                    | ((body[position + 6] & 0xff) << 8)
                    | (body[position + 7] & 0xff);
            int start = position + 8;
            int end = Math.min(body.length, start + Math.max(0, size));
            text.write(body, start, end - start);
            position = end;
        }
        return text.toString(StandardCharsets.UTF_8);
    }

    private static boolean multiplexed(byte[] body) {
        return body.length >= 8 && body[0] >= 0 && body[0] <= 2 && body[1] == 0 && body[2] == 0 && body[3] == 0;
    }
}
