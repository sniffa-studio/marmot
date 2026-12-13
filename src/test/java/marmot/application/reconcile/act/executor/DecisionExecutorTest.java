package marmot.application.reconcile.act.executor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;
import marmot.application.port.in.ReconcileResult;
import marmot.application.reconcile.decide.lifecycle.Stop;
import marmot.application.reconcile.decide.policy.Decision;
import marmot.application.reconcile.observe.Observation;
import marmot.domain.container.ContainerSnapshot;
import marmot.testdata.DesiredServers;

class DecisionExecutorTest {
    private static final Observation OBSERVATION =
            new Observation(DesiredServers.aServer().build(), ContainerSnapshot.MISSING);

    private record Unknown() implements Decision {}

    private static ActionHandler<Stop> stopping() {
        return new ActionHandler<>() {
            @Override
            public Class<Stop> handles() {
                return Stop.class;
            }

            @Override
            public ReconcileResult handle(Stop decision, Observation observation) {
                return ReconcileResult.STOPPED;
            }
        };
    }

    @Test
    void runsTheHandlerForTheDecision() throws Exception {
        DecisionExecutor executor = new DecisionExecutor(List.of(stopping()));

        assertThat(executor.execute(new Stop(), OBSERVATION)).isEqualTo(ReconcileResult.STOPPED);
    }

    @Test
    void aDecisionWithoutHandlerFailsLoudly() {
        DecisionExecutor executor = new DecisionExecutor(List.of(stopping()));

        assertThatThrownBy(() -> executor.execute(new Unknown(), OBSERVATION))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Unknown");
    }

    @Test
    void twoHandlersForOneDecisionAreRejected() {
        assertThatThrownBy(() -> new DecisionExecutor(List.of(stopping(), stopping())))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
