package marmot.bootstrap.lifecycle;

import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import marmot.common.shutdown.ShutdownHooks;

public final class Lifecycle {

    private static final Logger LOGGER = LoggerFactory.getLogger(Lifecycle.class);

    private final List<ShutdownStep> steps = new ArrayList<>();

    public Lifecycle closeLast(String name, Runnable action) {
        steps.add(new ShutdownStep(name, action));
        return this;
    }

    public List<String> order() {
        return steps.stream().map(ShutdownStep::name).toList();
    }

    public void installShutdownHook() {
        hooks().install();
    }

    public void shutdown() {
        hooks().runAll();
    }

    private ShutdownHooks hooks() {
        ShutdownHooks hooks = new ShutdownHooks((name, error) -> LOGGER.warn("shutdown step {} failed", name, error));
        steps.forEach(step -> hooks.register(step.name(), step.action()));
        return hooks;
    }
}
