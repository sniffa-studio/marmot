package marmot.application.reconcile.fleet;

import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import marmot.application.port.backend.DesiredStateSource;
import marmot.domain.server.DesiredServer;

public final class DesiredDiscovery {
    private static final Logger LOGGER = LoggerFactory.getLogger(DesiredDiscovery.class);

    private final DesiredStateSource source;
    private final String nodeId;
    private final Duration every;
    private final Predicate<IOException> absorbed;

    private volatile boolean stale = true;
    private long discoveredAt;
    private List<DesiredServer> last = List.of();

    public DesiredDiscovery(DesiredStateSource source, String nodeId, Duration every, Predicate<IOException> absorbed) {
        this.source = source;
        this.nodeId = nodeId;
        this.every = every;
        this.absorbed = absorbed;
    }

    public void markStale() {
        stale = true;
    }

    public synchronized Optional<List<DesiredServer>> desired() {
        long now = System.nanoTime();
        boolean due = stale || now - discoveredAt >= every.toNanos();
        if (!due) {
            return Optional.of(last);
        }
        stale = false;
        try {
            List<DesiredServer> desired = source.discoverServers(nodeId);
            discoveredAt = now;
            last = desired;
            return Optional.of(desired);
        } catch (IOException e) {
            stale = true;
            if (!absorbed.test(e)) {
                LOGGER.warn("discoverServers failed, skipping this tick", e);
            }
            return Optional.empty();
        }
    }
}
