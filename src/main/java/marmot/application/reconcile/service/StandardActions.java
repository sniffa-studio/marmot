package marmot.application.reconcile.service;

import java.util.List;
import marmot.application.reconcile.act.executor.ActionContext;
import marmot.application.reconcile.act.executor.DecisionExecutor;
import marmot.application.reconcile.act.failure.RestartHungAction;
import marmot.application.reconcile.act.failure.StopCrashLoopAction;
import marmot.application.reconcile.act.failure.WaitFailedAction;
import marmot.application.reconcile.act.lifecycle.HoldPreparedAction;
import marmot.application.reconcile.act.lifecycle.HoldSpareAction;
import marmot.application.reconcile.act.lifecycle.RecreateAction;
import marmot.application.reconcile.act.lifecycle.StopAction;
import marmot.application.reconcile.act.start.AwaitStartupAction;
import marmot.application.reconcile.act.start.ConfirmRunningAction;
import marmot.application.reconcile.act.start.StartNextRoundAction;
import marmot.application.reconcile.act.start.StartOrRetryAction;

public final class StandardActions {
    private StandardActions() {}

    public static DecisionExecutor create(ActionContext context) {
        return new DecisionExecutor(List.of(
                new StopAction(context),
                new HoldSpareAction(context),
                new HoldPreparedAction(context),
                new RecreateAction(context),
                new AwaitStartupAction(context),
                new ConfirmRunningAction(context),
                new StartNextRoundAction(context),
                new StartOrRetryAction(context),
                new RestartHungAction(context),
                new StopCrashLoopAction(context),
                new WaitFailedAction(context)));
    }
}
