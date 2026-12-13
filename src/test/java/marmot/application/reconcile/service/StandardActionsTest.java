package marmot.application.reconcile.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import marmot.application.reconcile.act.executor.DecisionExecutor;
import marmot.application.reconcile.decide.failure.RestartHung;
import marmot.application.reconcile.decide.failure.StopCrashLoop;
import marmot.application.reconcile.decide.failure.WaitFailed;
import marmot.application.reconcile.decide.lifecycle.HoldPrepared;
import marmot.application.reconcile.decide.lifecycle.HoldSpare;
import marmot.application.reconcile.decide.lifecycle.Recreate;
import marmot.application.reconcile.decide.lifecycle.Stop;
import marmot.application.reconcile.decide.policy.Decision;
import marmot.application.reconcile.decide.start.AwaitStartup;
import marmot.application.reconcile.decide.start.ConfirmRunning;
import marmot.application.reconcile.decide.start.StartNextRound;
import marmot.application.reconcile.decide.start.StartOrRetry;

class StandardActionsTest {
    @Test
    @SuppressWarnings("NullAway")
    void everyDecisionHasAHandler() {
        DecisionExecutor executor = StandardActions.create(null);

        List<Class<? extends Decision>> decisions = List.of(
                Stop.class,
                HoldSpare.class,
                HoldPrepared.class,
                Recreate.class,
                AwaitStartup.class,
                ConfirmRunning.class,
                StartNextRound.class,
                StartOrRetry.class,
                RestartHung.class,
                StopCrashLoop.class,
                WaitFailed.class);

        assertThat(decisions).allMatch(executor::handles);
    }
}
