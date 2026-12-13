package marmot.fake;

import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import marmot.application.port.runtime.ContainerRuntime;
import marmot.domain.container.ContainerSnapshot;
import marmot.domain.container.ContainerSpec;
import marmot.domain.container.ContainerStats;

public final class FakeContainerRuntime implements ContainerRuntime {
    public final Set<String> running = new HashSet<>();
    public final Set<String> existing = new HashSet<>();
    public final Set<String> paused = new HashSet<>();
    public final Set<String> invisibleToInspect = new HashSet<>();
    public final Set<String> unobtainableImages = new HashSet<>();
    public final Map<String, Integer> restartCounts = new HashMap<>();
    public final Map<String, Integer> exitCodes = new HashMap<>();
    public final Map<String, Instant> finishedAt = new HashMap<>();
    public final Map<String, String> specLabels = new HashMap<>();
    public final Map<String, String> containerLogs = new HashMap<>();
    public final Map<String, ContainerStats> stats = new HashMap<>();

    public final List<List<String>> inspectAllCalls = new ArrayList<>();
    public final List<List<String>> statsCalls = new ArrayList<>();
    public final List<String> runCalls = new ArrayList<>();
    public final List<ContainerSpec> runSpecs = new ArrayList<>();
    public final List<String> ensureImageCalls = new ArrayList<>();
    public final List<String> removed = new CopyOnWriteArrayList<>();
    public final List<String> removedOn = new CopyOnWriteArrayList<>();

    public boolean failNextInspectAll;
    public boolean failNextRun;
    public boolean failSpecContainers;
    public boolean failLogs;
    public boolean failStats;

    @Override
    public Map<String, ContainerSnapshot> inspectAll(List<String> containerNames) {
        if (failNextInspectAll) {
            failNextInspectAll = false;
            throw new IllegalStateException("simulated docker inspect failure");
        }
        inspectAllCalls.add(List.copyOf(containerNames));
        Map<String, ContainerSnapshot> answer = new HashMap<>();
        for (String name : containerNames) {
            answer.put(name, invisibleToInspect.contains(name) ? ContainerSnapshot.MISSING : snapshot(name));
        }
        return answer;
    }

    private ContainerSnapshot snapshot(String name) {
        if (!existing.contains(name) && !running.contains(name)) {
            return ContainerSnapshot.MISSING;
        }
        String label = specLabels.get(name);
        return new ContainerSnapshot(
                true,
                running.contains(name),
                restartCounts.getOrDefault(name, 0),
                label == null || label.isEmpty() ? null : label,
                exitCodes.getOrDefault(name, 0),
                paused.contains(name),
                finishedAt.get(name));
    }

    @Override
    public void pause(String containerName) {
        paused.add(containerName);
    }

    @Override
    public void unpause(String containerName) {
        paused.remove(containerName);
    }

    @Override
    public boolean isRunning(String containerName) {
        return running.contains(containerName);
    }

    @Override
    public boolean exists(String containerName) {
        return existing.contains(containerName) || running.contains(containerName);
    }

    @Override
    public List<String> specContainers() throws IOException {
        if (failSpecContainers) {
            throw new IOException("simulated docker ps failure");
        }
        return specLabels.keySet().stream().filter(this::exists).sorted().toList();
    }

    @Override
    public void run(ContainerSpec spec) throws IOException {
        if (failNextRun) {
            failNextRun = false;
            throw new IOException("simulated docker run failure");
        }
        runCalls.add(spec.name());
        runSpecs.add(spec);
        running.add(spec.name());
        existing.add(spec.name());
    }

    @Override
    public void ensureImage(String image) throws IOException {
        ensureImageCalls.add(image);
        if (unobtainableImages.contains(image)) {
            throw new IOException("simulated pull failure for " + image);
        }
    }

    @Override
    public void stopAndRemove(String containerName) {
        running.remove(containerName);
        existing.remove(containerName);
        paused.remove(containerName);
        removed.add(containerName);
        removedOn.add(Thread.currentThread().getName());
    }

    @Override
    public String logs(String containerName, int tailLines) throws IOException {
        if (failLogs) {
            throw new IOException("simulated logs failure");
        }
        return containerLogs.getOrDefault(containerName, "");
    }

    @Override
    public ContainerStats stats(String containerName) throws IOException {
        if (failStats) {
            throw new IOException("simulated stats failure");
        }
        return stats.getOrDefault(containerName, new ContainerStats(0, 0, 0));
    }

    @Override
    public Map<String, ContainerStats> stats(List<String> containerNames) {
        statsCalls.add(containerNames);
        Map<String, ContainerStats> result = new LinkedHashMap<>();
        for (String name : containerNames) {
            ContainerStats known = stats.get(name);
            if (known != null) {
                result.put(name, known);
            }
        }
        return result;
    }
}
