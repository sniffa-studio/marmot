package marmot.common.shutdown;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;

public final class ShutdownHooks {

    private record Hook(String name, Runnable action) {
    }

    private final List<Hook> hooks = new ArrayList<>();
    private final BiConsumer<String, Exception> onError;

    public ShutdownHooks() {
        this((name, e) -> { });
    }

    public ShutdownHooks(BiConsumer<String, Exception> onError) {
        this.onError = onError;
    }

    public ShutdownHooks register(String name, Runnable action) {
        hooks.add(new Hook(name, action));
        return this;
    }

    public void install() {
        Runtime.getRuntime().addShutdownHook(new Thread(this::runAll, "shutdown-hooks"));
    }

    public void runAll() {
        for (Hook hook : hooks) {
            try {
                hook.action().run();
            } catch (Exception e) {
                onError.accept(hook.name(), e);
            }
        }
    }
}
