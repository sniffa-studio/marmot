package marmot.application.reconcile.state;

import org.jspecify.annotations.Nullable;

public record ServerState(
        Readiness readiness,
        Preparation preparation,
        boolean confirmedAbsent,
        boolean unlabelled,
        boolean gaveUp,
        @Nullable LastReport lastReport) {
    public static final ServerState INITIAL =
            new ServerState(Readiness.WAITING, Preparation.NONE, false, false, false, null);

    public boolean answered() {
        return readiness == Readiness.ANSWERED;
    }

    public boolean prepared() {
        return preparation == Preparation.PREPARED;
    }

    public ServerState withReadiness(Readiness next) {
        return new ServerState(next, preparation, confirmedAbsent, unlabelled, gaveUp, lastReport);
    }

    public ServerState withPreparation(Preparation next) {
        return new ServerState(readiness, next, confirmedAbsent, unlabelled, gaveUp, lastReport);
    }

    public ServerState withConfirmedAbsent(boolean next) {
        return new ServerState(readiness, preparation, next, unlabelled, gaveUp, lastReport);
    }

    public ServerState withUnlabelled(boolean next) {
        return new ServerState(readiness, preparation, confirmedAbsent, next, gaveUp, lastReport);
    }

    public ServerState withGaveUp(boolean next) {
        return new ServerState(readiness, preparation, confirmedAbsent, unlabelled, next, lastReport);
    }

    public ServerState withLastReport(LastReport next) {
        return new ServerState(readiness, preparation, confirmedAbsent, unlabelled, gaveUp, next);
    }
}
