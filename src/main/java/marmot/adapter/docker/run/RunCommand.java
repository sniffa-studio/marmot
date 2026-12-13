package marmot.adapter.docker.run;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import marmot.config.ServerOperator;
import marmot.domain.container.ContainerSpec;
import marmot.domain.container.ResourceLimits;

public final class RunCommand {
    private static final Logger LOGGER = LoggerFactory.getLogger(RunCommand.class);

    private static final Set<String> LOAD_BEARING_ENV = Set.of("EULA", "ONLINE_MODE", "ENFORCE_SECURE_PROFILE");

    private static final Set<String> WARNED_OVERRIDES = ConcurrentHashMap.newKeySet();

    public static final String SPEC_LABEL = "marmot.spec";
    public static final String DEFAULT_NETWORK = "marmot";

    static final String SERVER_JAR = "server.jar";

    static final int DYNAMIC_CPU_SHARES = 512;

    static final String PAPER_CACHE_MOUNT = "/marmot-cache/";

    static final String MODERN_JVM_FLAGS =
            "-XX:+IgnoreUnrecognizedVMOptions -XX:+UseCompactObjectHeaders " + "-XX:+UseTransparentHugePages";

    static final List<String> LOG_ROTATION =
            List.of("--log-driver", "json-file", "--log-opt", "max-size=50m", "--log-opt", "max-file=2");

    private RunCommand() {}

    public static String formatOps(List<ServerOperator> serverOps) {
        return serverOps.stream().map(ServerOperator::entry).collect(Collectors.joining(","));
    }

    static List<String> build(ContainerSpec spec, String serverOps) {
        return build(spec, serverOps, ResourceLimits.NONE);
    }

    static List<String> build(ContainerSpec spec, String serverOps, ResourceLimits limits) {
        return build(spec, serverOps, limits, spec.image());
    }

    static List<String> build(ContainerSpec spec, String serverOps, ResourceLimits limits, String image) {
        return build(spec, serverOps, limits, image, DEFAULT_NETWORK);
    }

    public static List<String> build(
            ContainerSpec spec, String serverOps, ResourceLimits limits, String image, String network) {
        String hostBind = spec.reachableFromOutside() ? "" : "127.0.0.1:";

        String containerDataPath = spec.proxy() ? "/server" : "/data";
        String restart = spec.dynamic() ? "no" : "unless-stopped";

        List<String> command = new ArrayList<>(List.of(
                "docker",
                "create",
                "--name",
                spec.name(),
                "--restart",
                restart,
                "--label",
                SPEC_LABEL + "=" + spec.fingerprint(),
                "--network",
                network,
                "-v",
                spec.dataDir() + ":" + containerDataPath));
        command.addAll(List.of("-p", hostBind + spec.hostPort() + ":" + spec.containerPort()));
        command.addAll(LOG_ROTATION);
        if (spec.proxy()) {
            command.addAll(List.of("-p", spec.hostPort() + ":" + spec.containerPort() + "/udp"));
            if (spec.hostPort() != spec.containerPort()) {
                command.addAll(List.of("-p", spec.containerPort() + ":" + spec.containerPort() + "/udp"));
            }
        }
        if (spec.memoryMb() > 0) {
            command.addAll(List.of("-m", spec.memoryMb() + "m", "--memory-swap", spec.memoryMb() + "m"));
        }
        if (spec.dynamic()) {
            command.addAll(List.of("--cpu-shares", String.valueOf(DYNAMIC_CPU_SHARES)));
        }
        command.addAll(limits.flags(spec));
        if (spec.runsOwnJar()) {
            command.addAll(List.of("-w", containerDataPath, "--user", ContainerUser.UID_GID));
        }
        if (!spec.proxy() && !spec.runsOwnJar()) {
            command.addAll(List.of("-e", "EULA=TRUE"));

            if (spec.exposed()) {
                command.addAll(List.of("-e", "ONLINE_MODE=TRUE"));
            } else {
                command.addAll(List.of("-e", "ONLINE_MODE=FALSE"));
                command.addAll(List.of("-e", "ENFORCE_SECURE_PROFILE=FALSE"));
            }

            if (!serverOps.isBlank() && !spec.dynamic()) {
                command.addAll(List.of("-e", "OPS=" + serverOps));
            }

            command.addAll(List.of(
                    "-e",
                    "JVM_XX_OPTS=-XX:+UseG1GC -XX:+ParallelRefProcEnabled "
                            + "-XX:MaxGCPauseMillis=200 -XX:+UnlockExperimentalVMOptions -XX:+DisableExplicitGC "
                            + "-XX:G1NewSizePercent=30 -XX:G1MaxNewSizePercent=40 -XX:G1HeapRegionSize=8M "
                            + "-XX:G1ReservePercent=20 -XX:G1HeapWastePercent=5 -XX:G1MixedGCCountTarget=4 "
                            + "-XX:InitiatingHeapOccupancyPercent=15 -XX:G1MixedGCLiveThresholdPercent=90 "
                            + "-XX:G1RSetUpdatingPauseTimePercent=5 -XX:SurvivorRatio=32 -XX:+PerfDisableSharedMem "
                            + "-XX:MaxTenuringThreshold=1 " + MODERN_JVM_FLAGS + aotFlag(spec)));

            command.addAll(List.of("-e", "VIEW_DISTANCE=6", "-e", "SIMULATION_DISTANCE=6"));
            if (!spec.exposed()) {
                command.addAll(List.of("-e", "NETWORK_COMPRESSION_THRESHOLD=-1"));
            }
            if (spec.dynamic()) {
                command.addAll(List.of(
                        "-e",
                        "ALLOW_NETHER=false",
                        "-e",
                        "SYNC_CHUNK_WRITES=false",
                        "-e",
                        "SKIP_DOWNLOAD_DEFAULTS=true"));
            }
            if (spec.memoryMb() > 0) {
                int reserveMb = Math.max(1024, spec.memoryMb() / 4);
                int heapMb = Math.max(spec.memoryMb() - reserveMb, 512);
                command.addAll(List.of("-e", "MEMORY=" + heapMb + "M"));
            }
        }
        if (!spec.runsOwnJar()) {
            if (spec.serverType() != null && !spec.serverType().isBlank()) {
                command.addAll(List.of("-e", "TYPE=" + spec.serverType()));
            }
            if (spec.version() != null && !spec.version().isBlank()) {
                command.addAll(List.of("-e", "VERSION=" + spec.version()));
            }
            if (spec.usesCachedPaper()) {
                String jar = PAPER_CACHE_MOUNT + Path.of(spec.paperJar()).getFileName();
                command.addAll(List.of(
                        "-v", spec.paperJar() + ":" + jar + ":ro",
                        "-e", "PAPER_CUSTOM_JAR=" + jar));
                if (spec.usesAotCache()) {
                    command.addAll(List.of("-v", spec.paperAot() + ":" + aotMount(spec) + ":ro"));
                }
            }
        }
        if (spec.hasRcon()) {
            command.addAll(List.of(
                    "-p", "127.0.0.1:" + spec.rconPort() + ":25575",
                    "-e", "ENABLE_RCON=true",
                    "-e", "RCON_PASSWORD=" + spec.rconPassword()));
        }

        applyExtraEnv(command, spec);
        command.add(image);
        if (spec.runsOwnJar()) {
            command.addAll(javaCommand(spec, containerDataPath));
        }
        return command;
    }

    private static String aotFlag(ContainerSpec spec) {
        return spec.usesAotCache() ? " -XX:AOTCache=" + aotMount(spec) : "";
    }

    private static String aotMount(ContainerSpec spec) {
        return PAPER_CACHE_MOUNT + Path.of(spec.paperAot()).getFileName();
    }

    private static List<String> javaCommand(ContainerSpec spec, String containerDataPath) {
        List<String> java = new ArrayList<>(List.of("java"));
        java.addAll(List.of(MODERN_JVM_FLAGS.split(" ")));
        if (spec.memoryMb() > 0) {
            int reserveMb = Math.max(256, spec.memoryMb() / 4);
            java.add("-Xmx" + Math.max(spec.memoryMb() - reserveMb, 512) + "m");
        }
        java.addAll(List.of("-jar", containerDataPath + "/" + SERVER_JAR));
        return java;
    }

    private static void applyExtraEnv(List<String> command, ContainerSpec spec) {
        for (Map.Entry<String, String> entry : spec.extraEnv().entrySet()) {
            String key = entry.getKey();
            String own = LOAD_BEARING_ENV.contains(key) ? envValue(command, key) : null;
            if (own != null) {
                if (own.equalsIgnoreCase(entry.getValue())) {
                    LOGGER.debug(
                            "server {}: extraEnv sets {}={}, which the agent sets anyway",
                            spec.name(),
                            key,
                            entry.getValue());
                } else if (WARNED_OVERRIDES.add(spec.name() + "\u0000" + key)) {
                    LOGGER.warn(
                            "server {}: extraEnv overrides {}={} with {} - this is set deliberately by the "
                                    + "agent and changing it will likely break proxied connections to this server",
                            spec.name(),
                            key,
                            own,
                            entry.getValue());
                } else {
                    LOGGER.debug(
                            "server {}: extraEnv still overrides {}={} with {}",
                            spec.name(),
                            key,
                            own,
                            entry.getValue());
                }
            }
            command.addAll(List.of("-e", key + "=" + entry.getValue()));
        }
    }

    static String envValue(List<String> command, String key) {
        String prefix = key + "=";
        String value = null;
        for (int i = 1; i < command.size(); i++) {
            if ("-e".equals(command.get(i - 1)) && command.get(i).startsWith(prefix)) {
                value = command.get(i).substring(prefix.length());
            }
        }
        return value;
    }
}
