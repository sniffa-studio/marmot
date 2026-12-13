package marmot.health;

import marmot.common.health.HealthCheck;
import marmot.common.health.HealthStatus;
import marmot.domain.health.CrashLoopRule;

public final class ContainerHealthCheck implements HealthCheck {
    private final String containerName;
    private final int restarts;

    public ContainerHealthCheck(String containerName, int restarts) {
        this.containerName = containerName;
        this.restarts = restarts;
    }

    @Override
    public String name() {
        return containerName;
    }

    @Override
    public HealthStatus check() {
        if (CrashLoopRule.DEFAULT.crashLooping(restarts)) {
            return HealthStatus.unhealthy(CrashLoopRule.DEFAULT.describe(restarts));
        }
        return HealthStatus.ok();
    }
}
