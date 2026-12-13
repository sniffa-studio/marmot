package marmot.application.reconcile.observe;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import marmot.domain.server.DesiredServer;
import marmot.testdata.DesiredServers;

class HangProbeTest {
    private final DesiredServer server = DesiredServers.aServer()
            .id("srv1")
            .clientProjectId("proj1")
            .image("img")
            .desiredState(DesiredServer.DesiredState.RUNNING)
            .port(25566)
            .containerName("race-1")
            .rconPort(25576)
            .rconPassword("secret")
            .build();

    private final AtomicBoolean answers = new AtomicBoolean(true);
    private final MutableClock clock = new MutableClock();
    private final HangProbe watch = new HangProbe(probed -> answers.get(), clock);

    @Test
    void aServerThatStopsAnsweringIsHungAfterTheLimit() {
        assertFalse(watch.hung(server));
        answers.set(false);

        assertFalse(watch.hung(server));
        clock.advance(HangProbe.LIMIT.minusSeconds(15));
        assertFalse(watch.hung(server));
        clock.advance(Duration.ofSeconds(15));
        assertTrue(watch.hung(server));
        assertEquals(HangProbe.LIMIT, watch.silentFor("srv1"));
    }

    @Test
    void oneAnswerResetsTheCount() {
        watch.hung(server);
        answers.set(false);
        watch.hung(server);
        clock.advance(Duration.ofMinutes(2));
        watch.hung(server);

        answers.set(true);
        assertFalse(watch.hung(server));
        answers.set(false);
        clock.advance(Duration.ofMinutes(2));
        assertFalse(watch.hung(server));
    }

    @Test
    void aServerThatNeverAnsweredIsStillStartingNotHung() {
        answers.set(false);

        watch.hung(server);
        clock.advance(Duration.ofMinutes(30));

        assertFalse(watch.hung(server));
    }

    @Test
    void forgettingAServerWaitsForItToAnswerAgain() {
        watch.hung(server);
        answers.set(false);
        watch.hung(server);
        watch.forget("srv1");
        clock.advance(Duration.ofMinutes(10));

        assertFalse(watch.hung(server));
    }

    @Test
    void serversWithoutRconAreNeverProbed() {
        DesiredServer noRcon = DesiredServers.aServer()
                .id("srv2")
                .clientProjectId("proj1")
                .image("img")
                .desiredState(DesiredServer.DesiredState.RUNNING)
                .port(25567)
                .containerName("lobby-1")
                .build();
        HangProbe strict = new HangProbe(
                probed -> {
                    throw new AssertionError("must not probe " + probed.id());
                },
                clock);

        assertFalse(strict.hung(noRcon));
    }

    @Test
    void proxiesAreWatchedToo() {
        DesiredServer proxy = DesiredServers.aServer()
                .id("proxy")
                .clientProjectId("proj1")
                .image("img")
                .desiredState(DesiredServer.DesiredState.RUNNING)
                .port(25565)
                .containerName("proxy-1")
                .serverType("VELOCITY")
                .proxy(true)
                .build();
        assertFalse(watch.hung(proxy));
        answers.set(false);
        watch.hung(proxy);
        clock.advance(HangProbe.LIMIT);

        assertTrue(watch.hung(proxy));
    }

    @Test
    void aHealthyServerIsProbedOncePerMinute() {
        AtomicInteger probes = new AtomicInteger();
        HangProbe counting = new HangProbe(
                probed -> {
                    probes.incrementAndGet();
                    return true;
                },
                clock);

        counting.hung(server);
        clock.advance(Duration.ofSeconds(15));
        counting.hung(server);
        clock.advance(Duration.ofSeconds(45));
        counting.hung(server);

        assertEquals(2, probes.get());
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
