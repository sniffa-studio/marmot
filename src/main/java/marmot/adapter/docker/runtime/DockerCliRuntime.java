package marmot.adapter.docker.runtime;

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import marmot.adapter.docker.json.DockerOutput;
import marmot.adapter.docker.run.CommandRedaction;
import marmot.adapter.docker.run.ProcessRunner;
import marmot.adapter.docker.run.RunCommand;
import marmot.application.port.runtime.ContainerRuntime;
import marmot.config.ServerOperator;
import marmot.domain.container.ContainerSnapshot;
import marmot.domain.container.ContainerSpec;
import marmot.domain.container.ContainerStats;
import marmot.domain.container.ImagePins;
import marmot.domain.container.ResourceLimits;

public final class DockerCliRuntime implements ContainerRuntime {
    private static final Logger LOGGER = LoggerFactory.getLogger(DockerCliRuntime.class);

    private static final Duration COMMAND_TIMEOUT = Duration.ofMinutes(2);

    private static final Duration PULL_OR_RUN_TIMEOUT = Duration.ofMinutes(15);

    static final int STOP_TIMEOUT_SECONDS = 60;

    private final String serverOps;
    private final ResourceLimits limits;
    private final ImagePins pins;
    private final String network;
    private final Exec runner;

    interface Exec {
        ProcessRunner.Result run(Duration timeout, String... command) throws IOException, InterruptedException;
    }

    public DockerCliRuntime(List<ServerOperator> serverOps) {
        this(serverOps, ResourceLimits.NONE, ImagePins.NONE);
    }

    public DockerCliRuntime(List<ServerOperator> serverOps, ResourceLimits limits, ImagePins pins) {
        this(serverOps, limits, pins, RunCommand.DEFAULT_NETWORK);
    }

    public DockerCliRuntime(List<ServerOperator> serverOps, ResourceLimits limits, ImagePins pins, String network) {
        this(serverOps, limits, pins, network, ProcessRunner::run);
    }

    DockerCliRuntime(List<ServerOperator> serverOps, ResourceLimits limits, ImagePins pins, Exec runner) {
        this(serverOps, limits, pins, RunCommand.DEFAULT_NETWORK, runner);
    }

    DockerCliRuntime(
            List<ServerOperator> serverOps, ResourceLimits limits, ImagePins pins, String network, Exec runner) {
        this.runner = runner;
        this.network = network;
        this.serverOps = RunCommand.formatOps(serverOps);
        this.limits = limits;
        this.pins = pins;
    }

    @Override
    public Map<String, ContainerSnapshot> inspectAll(List<String> containerNames)
            throws IOException, InterruptedException {
        if (containerNames.isEmpty()) {
            return Map.of();
        }

        List<String> command = new ArrayList<>(List.of("docker", "inspect"));
        command.addAll(containerNames);
        command.add("--format");
        command.add(DockerOutput.INSPECT_FORMAT);

        Map<String, ContainerSnapshot> found =
                DockerOutput.parseInspect(execAllowingFailure(command.toArray(String[]::new)));

        Map<String, ContainerSnapshot> answer = new HashMap<>();
        for (String name : containerNames) {
            answer.put(name, found.getOrDefault(name, ContainerSnapshot.MISSING));
        }
        return answer;
    }

    @Override
    public boolean isRunning(String containerName) throws IOException, InterruptedException {
        String output = exec(
                "docker",
                "ps",
                "--filter",
                "name=^" + containerName + "$",
                "--filter",
                "status=running",
                "--format",
                "{{.Names}}");
        return output.lines().anyMatch(containerName::equals);
    }

    public void ensureNetwork() throws IOException, InterruptedException {
        String output = exec("docker", "network", "ls", "--filter", "name=^" + network + "$", "--format", "{{.Name}}");
        if (output.lines().noneMatch(network::equals)) {
            exec("docker", "network", "create", network);
            LOGGER.info("created docker network {}", network);
        }
    }

    public String network() {
        return network;
    }

    public void join(String container) throws IOException, InterruptedException {
        ProcessRunner.Result result = runner.run(COMMAND_TIMEOUT, "docker", "network", "connect", network, container);
        if (result.exitCode() != 0 && !result.output().contains("already exists")) {
            throw new IOException("could not connect " + container + " to the docker network " + network + ": "
                    + result.output().strip());
        }
    }

    @Override
    public boolean exists(String containerName) throws IOException, InterruptedException {
        String output =
                exec("docker", "ps", "-a", "--filter", "name=^" + containerName + "$", "--format", "{{.Names}}");
        return output.lines().anyMatch(containerName::equals);
    }

    @Override
    public List<String> specContainers() throws IOException, InterruptedException {
        String output =
                exec("docker", "ps", "-a", "--filter", "label=" + RunCommand.SPEC_LABEL, "--format", "{{.Names}}");
        return output.lines().map(String::trim).filter(line -> !line.isEmpty()).toList();
    }

    @Override
    public void run(ContainerSpec spec) throws IOException, InterruptedException {
        exec(
                PULL_OR_RUN_TIMEOUT,
                RunCommand.build(spec, serverOps, limits, pins.resolve(spec.image()), network)
                        .toArray(new String[0]));
        try {
            exec("docker", "start", spec.name());
        } catch (IOException | InterruptedException | RuntimeException e) {
            discardQuietly(spec.name());
            throw e;
        }
    }

    private void discardQuietly(String containerName) {
        try {
            runner.run(COMMAND_TIMEOUT, "docker", "rm", "-f", "-v", containerName);
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("could not remove the half-started container {}", containerName, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @Override
    public void ensureImage(String image) throws IOException, InterruptedException {
        if (image == null || image.isBlank()) {
            throw new IOException("no image is set for this server");
        }
        image = pins.resolve(image);
        if (alreadyHere(image)) {
            return;
        }
        LOGGER.info("image {} is not on this host yet, pulling it", image);
        exec(PULL_OR_RUN_TIMEOUT, "docker", "pull", image);
    }

    private boolean alreadyHere(String image) throws IOException, InterruptedException {
        return runner.run(COMMAND_TIMEOUT, "docker", "image", "inspect", image).exitCode() == 0;
    }

    @Override
    public void pause(String containerName) throws IOException, InterruptedException {
        exec("docker", "pause", containerName);
    }

    @Override
    public void unpause(String containerName) throws IOException, InterruptedException {
        exec("docker", "unpause", containerName);
    }

    @Override
    public void stopAndRemove(String containerName) throws IOException, InterruptedException {
        ContainerSnapshot snapshot =
                inspectAll(List.of(containerName)).getOrDefault(containerName, ContainerSnapshot.MISSING);
        if (!snapshot.exists()) {
            LOGGER.debug("{} is already gone", containerName);
            return;
        }
        if (snapshot.paused()) {
            execAllowingFailure("docker", "unpause", containerName);
        }
        if (execUnlessGone("docker", "stop", "-t", String.valueOf(STOP_TIMEOUT_SECONDS), containerName)) {
            execUnlessGone("docker", "rm", "-v", containerName);
        }
    }

    static boolean alreadyGone(ProcessRunner.Result result) {
        return result.exitCode() != 0 && result.output().contains("No such container");
    }

    private boolean execUnlessGone(String... command) throws IOException, InterruptedException {
        ProcessRunner.Result result = runner.run(COMMAND_TIMEOUT, command);
        if (alreadyGone(result)) {
            LOGGER.debug("{} is already gone", command[command.length - 1]);
            return false;
        }
        requireSuccess(result, command);
        return true;
    }

    public void pruneImages() {
        try {
            exec("docker", "image", "prune", "-f");
        } catch (IOException e) {
            LOGGER.warn("pruning unused images failed", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @Override
    public String logs(String containerName, int tailLines) throws IOException, InterruptedException {
        return exec("docker", "logs", "--tail", String.valueOf(tailLines), containerName);
    }

    @Override
    public ContainerStats stats(String containerName) throws IOException, InterruptedException {
        String output = exec("docker", "stats", "--no-stream", "--format", DockerOutput.STATS_FORMAT, containerName)
                .trim();
        return DockerOutput.parseStatsLine(output);
    }

    @Override
    public Map<String, ContainerStats> stats(List<String> containerNames) throws IOException, InterruptedException {
        if (containerNames.isEmpty()) {
            return Map.of();
        }

        List<String> command =
                new ArrayList<>(List.of("docker", "stats", "--no-stream", "--format", DockerOutput.NAMED_STATS_FORMAT));
        command.addAll(containerNames);
        return DockerOutput.parseNamedStats(exec(command.toArray(new String[0])));
    }

    private String execAllowingFailure(String... command) throws IOException, InterruptedException {
        return runner.run(COMMAND_TIMEOUT, command).output();
    }

    private String exec(String... command) throws IOException, InterruptedException {
        return exec(COMMAND_TIMEOUT, command);
    }

    private String exec(Duration timeout, String... command) throws IOException, InterruptedException {
        ProcessRunner.Result result = runner.run(timeout, command);
        requireSuccess(result, command);
        return result.output();
    }

    private static void requireSuccess(ProcessRunner.Result result, String... command) throws IOException {
        if (result.exitCode() != 0) {
            throw new IOException("docker command failed (exit " + result.exitCode() + "): "
                    + String.join(" ", CommandRedaction.redacted(command)) + "\n" + result.output());
        }
    }
}
