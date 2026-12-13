package marmot.application.reconcile.decide.rule;

import java.util.Optional;
import marmot.application.reconcile.decide.lifecycle.HoldPrepared;
import marmot.application.reconcile.decide.policy.Decision;
import marmot.application.reconcile.decide.policy.PolicyRule;
import marmot.application.reconcile.observe.Observation;
import marmot.application.reconcile.observe.Probes;
import marmot.domain.server.DesiredServer;
import marmot.files.directory.ServerDirectories;

public final class PreparedRule implements PolicyRule {
    @Override
    public Optional<Decision> evaluate(Observation observation, Probes probes) {
        DesiredServer server = observation.server();
        if (server.prepared() && !observation.container().exists() && ServerDirectories.isDynamic(server.template())) {
            return Optional.of(new HoldPrepared());
        }
        return Optional.empty();
    }
}
