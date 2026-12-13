package marmot.application.reconcile.decide.rule;

import java.util.List;
import marmot.application.reconcile.decide.policy.ServerPolicy;

public final class StandardPolicy {
    private StandardPolicy() {}

    public static ServerPolicy create() {
        return new ServerPolicy(
                List.of(new StoppedRule(), new PreparedRule(), new RunningRule(), new RoundEndRule(), new RetryRule()));
    }
}
