package marmot.application.reconcile.observe;

import marmot.domain.container.ContainerSnapshot;
import marmot.domain.server.DesiredServer;

public record Observation(DesiredServer server, ContainerSnapshot container) {}
