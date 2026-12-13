package marmot.common.health;

public interface HealthCheck {

    String name();

    HealthStatus check();
}
