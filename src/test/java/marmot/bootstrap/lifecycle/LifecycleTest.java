package marmot.bootstrap.lifecycle;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class LifecycleTest {

    @Test
    void stepsCloseInTheOrderTheyWereRegistered() {
        List<String> closed = new ArrayList<>();
        Lifecycle lifecycle = new Lifecycle()
                .closeLast("stop intake", () -> closed.add("intake"))
                .closeLast("drain work", () -> closed.add("work"))
                .closeLast("close connections", () -> closed.add("connections"));

        lifecycle.shutdown();

        assertThat(closed).containsExactly("intake", "work", "connections");
        assertThat(lifecycle.order()).containsExactly("stop intake", "drain work", "close connections");
    }

    @Test
    void aFailingStepDoesNotStopTheOnesAfterIt() {
        List<String> closed = new ArrayList<>();
        Lifecycle lifecycle = new Lifecycle()
                .closeLast("broken", () -> {
                    throw new IllegalStateException("simulated");
                })
                .closeLast("backend channel", () -> closed.add("backend"));

        lifecycle.shutdown();

        assertThat(closed).containsExactly("backend");
    }
}
