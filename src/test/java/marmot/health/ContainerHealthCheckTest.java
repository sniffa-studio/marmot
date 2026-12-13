package marmot.health;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import marmot.common.health.HealthStatus;

class ContainerHealthCheckTest {
    @Test
    void healthyBelowThreshold() {
        assertTrue(new ContainerHealthCheck("mc-proj1", 2).check().healthy());
    }

    @Test
    void unhealthyAtTheThreshold() {
        HealthStatus status = new ContainerHealthCheck("mc-proj1", 5).check();

        assertFalse(status.healthy());
    }

    @Test
    void unhealthyAboveTheThreshold() {
        assertFalse(new ContainerHealthCheck("mc-proj1", 9).check().healthy());
    }

    @Test
    void nameIsTheContainerName() {
        assertEquals("mc-proj1", new ContainerHealthCheck("mc-proj1", 0).name());
    }
}
