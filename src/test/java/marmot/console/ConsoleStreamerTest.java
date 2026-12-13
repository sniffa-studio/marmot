package marmot.console;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import marmot.domain.server.DesiredServer;
import marmot.fake.FakeAgentBackendClient;
import marmot.testdata.DesiredServers;

class ConsoleStreamerTest {
    private static final String NODE_ID = "node-1";

    private static final DesiredServer SERVER = DesiredServers.aServer()
            .id("srv1")
            .clientProjectId("proj1")
            .image("example/proj1:latest")
            .desiredState(DesiredServer.DesiredState.RUNNING)
            .port(25566)
            .containerName("mc-proj1")
            .build();

    private final FakeAgentBackendClient backend = new FakeAgentBackendClient();
    private final List<FakeFollow> follows = new ArrayList<>();
    private List<DesiredServer> known = List.of();
    private List<DesiredServer> running = List.of();

    private ConsoleStreamer streamer() {
        return new ConsoleStreamer(
                backend, () -> known, () -> running, NODE_ID, (serverId, containerName, since, send) -> {
                    FakeFollow follow = new FakeFollow(containerName, since, send);
                    follows.add(follow);
                    return follow;
                });
    }

    @Test
    void followsAWantedServerOnceItBecomesKnown() {
        ConsoleStreamer streamer = streamer();

        streamer.apply(Set.of("srv1"));
        assertTrue(follows.isEmpty());

        known = List.of(SERVER);
        running = List.of(SERVER);
        streamer.refresh();

        assertEquals(1, follows.size());
        assertEquals("mc-proj1", follows.get(0).containerName);
    }

    @Test
    void keepsAFollowThatIsStillRunning() {
        known = List.of(SERVER);
        running = List.of(SERVER);
        ConsoleStreamer streamer = streamer();

        streamer.apply(Set.of("srv1"));
        streamer.refresh();
        streamer.apply(Set.of("srv1"));

        assertEquals(1, follows.size());
    }

    @Test
    void followsAgainAfterTheContainerComesBack() {
        known = List.of(SERVER);
        running = List.of(SERVER);
        ConsoleStreamer streamer = streamer();
        streamer.apply(Set.of("srv1"));

        Instant ended = Instant.parse("2026-10-14T07:00:00Z");
        follows.get(0).finished = true;
        follows.get(0).endedAt = ended;
        running = List.of();
        streamer.refresh();
        assertEquals(1, follows.size());

        running = List.of(SERVER);
        streamer.refresh();

        assertEquals(2, follows.size());
        assertFalse(follows.get(1).finished);
        assertNull(follows.get(0).since);
        assertEquals(ended, follows.get(1).since);
        assertEquals(
                List.of(new FakeAgentBackendClient.PushedConsole("srv1", List.of(ConsoleStreamer.STARTED_MARKER))),
                backend.pushed);
    }

    @Test
    void stopsFollowingWhenNobodyIsReading() {
        known = List.of(SERVER);
        running = List.of(SERVER);
        ConsoleStreamer streamer = streamer();
        streamer.apply(Set.of("srv1"));

        streamer.apply(Set.of());

        assertTrue(follows.get(0).stopped);
    }

    @Test
    void stopEndsEveryFollowAndStartsNoNewOnes() {
        known = List.of(SERVER);
        running = List.of(SERVER);
        ConsoleStreamer streamer = streamer();
        streamer.apply(Set.of("srv1"));

        streamer.stop();
        streamer.apply(Set.of("srv1"));
        streamer.refresh();

        assertTrue(follows.get(0).stopped);
        assertEquals(1, follows.size());
    }

    @Test
    void pushesFollowedLinesToTheBackend() {
        known = List.of(SERVER);
        running = List.of(SERVER);
        ConsoleStreamer streamer = streamer();
        streamer.apply(Set.of("srv1"));

        follows.get(0).send.accept(List.of("[Server] Done"));

        assertEquals(
                List.of(new FakeAgentBackendClient.PushedConsole("srv1", List.of("[Server] Done"))), backend.pushed);
    }

    private static final class FakeFollow implements ConsoleStreamer.Follow {
        private final String containerName;
        private final Consumer<List<String>> send;
        private final Instant since;
        private boolean finished;
        private boolean stopped;
        private Instant endedAt;

        private FakeFollow(String containerName, Instant since, Consumer<List<String>> send) {
            this.containerName = containerName;
            this.since = since;
            this.send = send;
        }

        @Override
        public boolean finished() {
            return finished;
        }

        @Override
        public Instant endedAt() {
            return endedAt;
        }

        @Override
        public void stop() {
            stopped = true;
        }
    }
}
