package marmot.adapter.docker.json;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import marmot.adapter.docker.run.RunCommand;
import marmot.domain.container.ContainerSnapshot;
import marmot.domain.container.ContainerStats;

public final class DockerOutput {
    private static final Logger LOGGER = LoggerFactory.getLogger(DockerOutput.class);

    static final String LABELS_FORMAT = "{{json .Config.Labels}}";

    public static final String INSPECT_FORMAT =
            "{{.Name}}\t{{.State.Running}}\t{{.RestartCount}}\t{{.State.ExitCode}}\t{{.State.Paused}}\t{{.State.FinishedAt}}\t"
                    + LABELS_FORMAT;

    public static final String STATS_FORMAT = "{{.CPUPerc}}|{{.MemUsage}}";

    public static final String NAMED_STATS_FORMAT = "{{.Name}}|" + STATS_FORMAT;

    private static final ObjectMapper LABELS = new ObjectMapper();

    private DockerOutput() {}

    public static Map<String, ContainerSnapshot> parseInspect(String output) {
        Map<String, ContainerSnapshot> found = new HashMap<>();
        for (String line : output.split("\n")) {
            String[] fields = line.split("\t", -1);
            if (fields.length < 5 || fields.length > 7) {
                continue;
            }
            boolean paused = fields.length >= 6 && Boolean.parseBoolean(fields[4].trim());
            Instant finishedAt = fields.length == 7 ? parseFinishedAt(fields[5].trim()) : null;
            String labels = fields[fields.length - 1].trim();

            String name = fields[0].trim();
            if (name.startsWith("/")) {
                name = name.substring(1);
            }

            found.put(
                    name,
                    new ContainerSnapshot(
                            true,
                            Boolean.parseBoolean(fields[1].trim()),
                            parseRestartCount(fields[2].trim(), name),
                            specLabelFrom(labels, name),
                            parseExitCode(fields[3].trim()),
                            paused,
                            finishedAt));
        }
        return found;
    }

    static String specLabelFrom(String labelsJson, String containerName) {
        if (labelsJson == null || labelsJson.isBlank() || "null".equals(labelsJson)) {
            return null;
        }
        try {
            JsonNode value = LABELS.readTree(labelsJson).get(RunCommand.SPEC_LABEL);
            return value == null || value.isNull() ? null : value.asText();
        } catch (IOException e) {
            LOGGER.warn("unreadable label JSON for {}, treating the container as unlabelled", containerName, e);
            return null;
        }
    }

    static int parseExitCode(String value) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    static Instant parseFinishedAt(String value) {
        try {
            return Instant.parse(value);
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    static int parseRestartCount(String value, String containerName) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            LOGGER.warn("unreadable RestartCount '{}' for {}, treating it as 0", value, containerName);
            return 0;
        }
    }

    public static Map<String, ContainerStats> parseNamedStats(String output) {
        Map<String, ContainerStats> byName = new LinkedHashMap<>();
        for (String line : output.lines().toList()) {
            if (line.isBlank()) {
                continue;
            }
            String[] parts = line.split("\\|", 2);
            byName.put(parts[0], parseStatsLine(parts.length > 1 ? parts[1] : ""));
        }
        return byName;
    }

    public static ContainerStats parseStatsLine(String cpuAndMem) {
        String[] parts = cpuAndMem.split("\\|", 2);
        double cpuPercent = parsePercent(parts[0]);
        String memUsage = parts.length > 1 ? parts[1] : "0MiB / 0MiB";
        String[] memParts = memUsage.split("/", 2);
        long usedMb = parseSizeToMb(memParts[0]);
        long limitMb = memParts.length > 1 ? parseSizeToMb(memParts[1]) : 0;
        return new ContainerStats(cpuPercent, usedMb, limitMb);
    }

    static double parsePercent(String value) {
        try {
            return Double.parseDouble(value.replace("%", "").trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    static long parseSizeToMb(String value) {
        String trimmed = value.trim();
        String unit = trimmed.replaceAll("[0-9.]", "");
        String number = trimmed.replaceAll("[^0-9.]", "");
        double multiplier = switch (unit) {
            case "GiB" -> 1024;
            case "KiB" -> 1.0 / 1024;
            case "GB" -> 1000;
            case "kB", "KB" -> 1.0 / 1000;
            case "B" -> 1.0 / (1024 * 1024);
            default -> 1;
        };
        try {
            return Math.round(Double.parseDouble(number) * multiplier);
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
