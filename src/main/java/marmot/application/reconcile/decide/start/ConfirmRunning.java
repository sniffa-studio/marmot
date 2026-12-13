package marmot.application.reconcile.decide.start;

import marmot.application.reconcile.decide.policy.Decision;

public record ConfirmRunning(boolean thaw) implements Decision {}
