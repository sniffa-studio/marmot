package marmot.application.reconcile.decide.rule;

import java.util.Optional;
import marmot.application.reconcile.decide.failure.RestartHung;
import marmot.application.reconcile.decide.failure.StopCrashLoop;
import marmot.application.reconcile.decide.lifecycle.HoldSpare;
import marmot.application.reconcile.decide.lifecycle.Recreate;
import marmot.application.reconcile.decide.policy.Decision;
import marmot.application.reconcile.decide.policy.PolicyRule;
import marmot.application.reconcile.decide.start.AwaitStartup;
import marmot.application.reconcile.decide.start.ConfirmRunning;
import marmot.application.reconcile.observe.Observation;
import marmot.application.reconcile.observe.Probes;
import marmot.domain.container.ContainerSnapshot;
import marmot.domain.server.DesiredServer;

public final class RunningRule implements PolicyRule {
    @Override
    public Optional<Decision> evaluate(Observation observation, Probes probes) {
        ContainerSnapshot container = observation.container();
        if (!container.running()) {
            return Optional.empty();
        }
        return Optional.of(decide(observation.server(), container, probes));
    }

    private static Decision decide(DesiredServer server, ContainerSnapshot container, Probes probes) {
        Optional<String> crashLoop = probes.crashLoop();
        if (crashLoop.isPresent()) {
            return new StopCrashLoop(crashLoop.get());
        }
        if (probes.drifted()) {
            return new Recreate();
        }
        if (container.paused() && !server.standby()) {
            return new ConfirmRunning(true);
        }
        if (!container.paused() && !probes.answered()) {
            return new AwaitStartup();
        }
        if (server.standby()) {
            return new HoldSpare();
        }
        if (probes.hung()) {
            return new RestartHung();
        }
        return new ConfirmRunning(false);
    }
}
