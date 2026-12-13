package marmot.adapter.minecraft;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import marmot.application.port.runtime.RconClient;
import marmot.application.port.runtime.RconConnector;
import marmot.application.reconcile.observe.HangProbe;
import marmot.domain.server.DesiredServer;
import marmot.testdata.DesiredServers;

class MinecraftLivenessTest {
    private final DesiredServer server = DesiredServers.aServer()
            .id("srv1")
            .port(25566)
            .containerName("race-1")
            .rconPort(25576)
            .rconPassword("secret")
            .build();

    private final MutableClock clock = new MutableClock();

    private static final DesiredServer ROUND = DesiredServers.aServer()
            .id("srv3")
            .clientProjectId("proj1")
            .image("img")
            .desiredState(DesiredServer.DesiredState.RUNNING)
            .port(25700)
            .containerName("pillarsoffortune-1")
            .rconPort(25710)
            .rconPassword("secret")
            .version("26.2")
            .memoryMb(2048)
            .template("pillarsoffortune")
            .build();

    private static RconConnector replying(String reply) {
        return (host, port, password) -> new RconClient() {
            @Override
            public String sendCommand(String command) {
                return reply;
            }

            @Override
            public void close() {}
        };
    }

    @Test
    void aRoundWhoseStatusPingNeverCompletesIsNotAnswering() {
        assertFalse(MinecraftLiveness.answers(
                ROUND, replying("There are 0 of a max of 16 players online"), (host, port) -> false));
        assertTrue(MinecraftLiveness.answers(
                ROUND, replying("There are 0 of a max of 16 players online"), (host, port) -> port == 25700));
    }

    @Test
    void aRoundThatCanOnlySayItCannotRunCommandsIsNotAnswering() {
        assertFalse(MinecraftLiveness.answers(ROUND, replying("Cannot perform command async"), (host, port) -> true));
    }

    @Test
    void aStaticServerOnlyNeedsRconToAnswer() {
        assertTrue(MinecraftLiveness.answers(server, replying("Cannot perform command async"), (host, port) -> false));
        assertFalse(MinecraftLiveness.answers(
                server,
                (host, port, password) -> {
                    throw new IOException("refused");
                },
                (host, port) -> true));
    }

    @Test
    void aRoundStuckInShutdownIsRestartedAfterTheLimit() {
        AtomicBoolean pingAnswers = new AtomicBoolean(true);
        HangProbe rounds = new HangProbe(
                probed -> MinecraftLiveness.answers(
                        probed,
                        replying("There are 0 of a max of 16 players online"),
                        (host, port) -> pingAnswers.get()),
                clock);

        assertFalse(rounds.hung(ROUND));
        pingAnswers.set(false);
        clock.advance(HangProbe.PROBE_EVERY);
        assertFalse(rounds.hung(ROUND));
        clock.advance(HangProbe.LIMIT);

        assertTrue(rounds.hung(ROUND));
    }

    private static final class MutableClock extends Clock {
        private Instant now = Instant.parse("2026-10-14T12:00:00Z");

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
