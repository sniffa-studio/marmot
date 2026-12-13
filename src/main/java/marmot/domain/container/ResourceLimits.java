package marmot.domain.container;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

public record ResourceLimits(double dynamicCpus, double staticCpus, int defaultMemoryMb, int pidsLimit, int hostCpus) {
    public static final ResourceLimits NONE = new ResourceLimits(0, 0, 0, 0, 0);

    private static final Set<String> HEAP_ENV = Set.of("MEMORY", "MAX_MEMORY", "INIT_MEMORY", "JVM_OPTS");

    public List<String> flags(ContainerSpec spec) {
        List<String> flags = new ArrayList<>();
        double cpus = spec.dynamic() ? dynamicCpus : staticCpus;
        if (cpus > 0) {
            flags.addAll(List.of("--cpus", format(hostCpus > 0 ? Math.min(cpus, hostCpus) : cpus)));
        }
        if (pidsLimit > 0) {
            flags.addAll(List.of("--pids-limit", String.valueOf(pidsLimit)));
        }
        if (defaultsMemory(spec)) {
            flags.addAll(List.of("-m", defaultMemoryMb + "m", "--memory-swap", defaultMemoryMb + "m"));
        }
        return flags;
    }

    public boolean defaultsMemory(ContainerSpec spec) {
        return defaultMemoryMb > 0
                && spec.memoryMb() <= 0
                && !spec.proxy()
                && !spec.runsOwnJar()
                && spec.extraEnv().keySet().stream().noneMatch(HEAP_ENV::contains);
    }

    public static String format(double cpus) {
        return BigDecimal.valueOf(cpus).stripTrailingZeros().toPlainString();
    }
}
