package marmot.reconcile.assembly;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import marmot.common.scheduling.Scheduler;
import marmot.backend.ReconnectingStream;
import marmot.application.port.backend.DesiredStateSource;

public final class ServerChangeStream {
    private static final Logger LOGGER = LoggerFactory.getLogger(ServerChangeStream.class);

    private static final Duration COALESCE = Duration.ofMillis(500);

    private final DesiredStateSource backend;
    private final Reconciler reconciler;
    private final String nodeId;
    private final ReconnectingStream stream;

    private final AtomicInteger pending = new AtomicInteger();

    private final Scheduler.Trigger reconcileSoon = Scheduler.builder("marmot-nudged-reconcile")
            .onError(e -> LOGGER.error("nudged reconcile failed", e))
            .build()
            .coalescing(COALESCE, this::reconcile);

    public ServerChangeStream(DesiredStateSource backend, Reconciler reconciler, String nodeId) {
        this.backend = backend;
        this.reconciler = reconciler;
        this.nodeId = nodeId;
        this.stream = new ReconnectingStream("server change stream", this::open, this::changed);
    }

    public void start() {
        stream.start();
    }

    private void open() {
        backend.watchServerChanges(nodeId, new DesiredStateSource.ServerChangeListener() {
            @Override
            public void onChanged(String serverId, String reason) {
                stream.delivered();
                LOGGER.debug("server {} changed ({})", serverId, reason);
                pending.incrementAndGet();
                changed();
            }

            @Override
            public void onClosed(Throwable error) {
                stream.closed(error);
            }
        });
    }

    private void changed() {
        reconciler.serversChanged();
        reconcileSoon.fire();
    }

    private void reconcile() {
        LOGGER.debug("reconciling after {} change(s)", pending.getAndSet(0));
        reconciler.tick();
    }
}
