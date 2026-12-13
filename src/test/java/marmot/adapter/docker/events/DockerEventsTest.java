package marmot.adapter.docker.events;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class DockerEventsTest {
    @Test
    void readsTheActionAndTheContainer() {
        assertEquals(Optional.of(new DockerEvents.Event("die", "race-1")), DockerEvents.parse("die race-1"));
        assertEquals(Optional.empty(), DockerEvents.parse(""));
        assertEquals(Optional.empty(), DockerEvents.parse("die"));
    }

    @Test
    void passesEveryLineOnUntilTheStreamEnds() throws Exception {
        List<DockerEvents.Event> seen = new ArrayList<>();
        DockerEvents events = new DockerEvents(
                () -> new ProcessBuilder("sh", "-c", "printf 'die race-1\\n\\ndie race-2\\n'").start(), seen::add);

        events.readOnce();

        assertEquals(List.of(new DockerEvents.Event("die", "race-1"), new DockerEvents.Event("die", "race-2")), seen);
    }

    @Test
    void aFailingListenerDoesNotStopTheStream() throws Exception {
        List<String> seen = new ArrayList<>();
        DockerEvents events = new DockerEvents(
                () -> new ProcessBuilder("sh", "-c", "printf 'die race-1\\ndie race-2\\n'").start(), event -> {
                    seen.add(event.container());
                    if (event.container().equals("race-1")) {
                        throw new IllegalStateException("boom");
                    }
                });

        events.readOnce();

        assertEquals(List.of("race-1", "race-2"), seen);
    }
}
