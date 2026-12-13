package marmot.bootstrap.lifecycle;

public record ShutdownStep(String name, Runnable action) {}
