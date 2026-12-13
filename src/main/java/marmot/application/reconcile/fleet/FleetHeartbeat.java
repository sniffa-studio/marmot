package marmot.application.reconcile.fleet;

@FunctionalInterface
public interface FleetHeartbeat {
    void beat(int serverCount);
}
