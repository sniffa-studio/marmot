package marmot.application.port.in;

import marmot.domain.container.ContainerSnapshot;
import marmot.domain.server.DesiredServer;

public interface ReconcileServer {
    ReconcileResult reconcile(DesiredServer server, ContainerSnapshot listed);
}
