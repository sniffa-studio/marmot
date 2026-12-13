package marmot.application.reconcile.act.executor;

import marmot.application.port.runtime.ContainerRuntime;
import marmot.application.port.runtime.SpecFactory;
import marmot.application.port.storage.ServerFiles;
import marmot.application.port.storage.StatusRepository;
import marmot.application.reconcile.act.support.CrashLogs;
import marmot.application.reconcile.act.support.LatestStats;
import marmot.application.reconcile.act.support.StatusReporter;
import marmot.application.reconcile.observe.HangProbe;
import marmot.application.reconcile.observe.Observer;
import marmot.application.reconcile.state.ServerStates;
import marmot.domain.retry.RetryRule;
import marmot.domain.round.RoundEndClassifier;
import marmot.drain.GracefulStop;
import marmot.health.RestartWindow;

public record ActionContext(
        ContainerRuntime runtime,
        StatusRepository statuses,
        StatusReporter reporter,
        ServerFiles files,
        SpecFactory specs,
        GracefulStop gracefulStop,
        HangProbe hang,
        RestartWindow restarts,
        ServerStates states,
        LatestStats stats,
        CrashLogs logs,
        Observer observer,
        RoundEndClassifier rounds,
        RetryRule retry) {}
