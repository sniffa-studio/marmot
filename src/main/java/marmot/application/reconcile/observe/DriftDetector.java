package marmot.application.reconcile.observe;

import java.util.function.Function;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import marmot.application.reconcile.state.ServerStates;
import marmot.domain.container.ContainerSnapshot;
import marmot.domain.server.DesiredServer;

public final class DriftDetector {
    private static final Logger LOGGER = LoggerFactory.getLogger(DriftDetector.class);

    private final Function<DesiredServer, String> fingerprint;
    private final ServerStates states;

    public DriftDetector(Function<DesiredServer, String> fingerprint, ServerStates states) {
        this.fingerprint = fingerprint;
        this.states = states;
    }

    public boolean drifted(DesiredServer server, ContainerSnapshot container) {
        String name = server.containerName();
        String stamped = container.specLabel();
        if (stamped == null || stamped.isBlank()) {
            if (!states.of(name).unlabelled()) {
                states.update(name, state -> state.withUnlabelled(true));
                LOGGER.warn(
                        "server {} runs a container this agent did not create - it carries no spec label, so "
                                + "configuration changes (memory, env, version) cannot be detected and will not take "
                                + "effect until someone restarts it once by hand",
                        server.id());
            }
            return false;
        }
        if (states.of(name).unlabelled()) {
            states.update(name, state -> state.withUnlabelled(false));
        }
        return !stamped.equals(fingerprint.apply(server));
    }
}
