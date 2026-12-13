package marmot.bootstrap.wiring;

import java.time.Instant;
import marmot.common.scheduling.NamedPeriodicTask;
import marmot.concurrency.KeyedLanes;
import marmot.metrics.AgentMetrics;

public final class ObservabilityWiring {
    private ObservabilityWiring() {}

    public static void serverGauges(AgentMetrics metrics, ReconcileWiring reconcile) {
        KeyedLanes workers = reconcile.workers();
        metrics.gauge(
                "marmot.servers.running",
                "Servers this agent keeps running",
                () -> reconcile.reconciler().lastRunningServers().size());
        metrics.gauge(
                "marmot.servers.known",
                "Servers this node is meant to have",
                () -> reconcile.reconciler().lastKnownServers().size());
        metrics.gauge("marmot.workers.busy", "Servers whose worker is busy right now", workers::busyCount);
        metrics.gauge(
                "marmot.workers.stuck",
                "Servers whose worker has been busy for more than 15 minutes",
                workers::stuckCount);
        metrics.counter(
                "marmot.workers.skipped",
                "Work skipped because the worker of its server was busy",
                workers::skippedCount);
    }

    public static void reconcileGauge(AgentMetrics metrics, NamedPeriodicTask reconcileTask) {
        metrics.gauge(
                "marmot.reconcile.last.success.seconds",
                "When the periodic reconcile loop last finished a tick, in seconds since the epoch",
                () -> reconcileTask.lastSuccess().map(Instant::getEpochSecond).orElse(0L));
    }
}
