package marmot.application.reconcile.decide.failure;

import marmot.application.reconcile.decide.policy.Decision;

public record StopCrashLoop(String detail) implements Decision {}
