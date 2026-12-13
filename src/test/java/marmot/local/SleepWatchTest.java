package marmot.local;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import marmot.config.MarmotConfig;
import marmot.domain.server.DesiredServer;
import marmot.domain.status.ReportedStats;
import marmot.domain.status.RunState;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SleepWatchTest {
    @TempDir
    Path dir;

    private final MovingClock clock = new MovingClock();
    private LocalBackend backend;
    private SleepWatch watch;

    @BeforeEach
    void start() throws Exception {
        Path file = dir.resolve("marmot.yml");
        Files.writeString(file, """
                sleep-after: 10m
                templates:
                  game:
                    sleep-after: 45s
                servers:
                  lobby:
                    port: 25566
                    sleep-after: "off"
                  survival:
                    port: 25567
                  game-1:
                    port: 25568
                    template: game
                  proxy:
                    port: 25577
                    type: VELOCITY
                """);
        backend = new LocalBackend(
                ConfigSource.fixed(MarmotConfig.load(file, name -> null)),
                new ServerStore(dir.resolve("servers.json")),
                "0123456789abcdef0123456789abcdef".getBytes(StandardCharsets.UTF_8),
                clock);
        watch = new SleepWatch(backend, clock);
    }

    @Test
    void anEmptyServerFallsAsleepAfterItsTime() throws Exception {
        empty("game-1");
        watch.tick();
        clock.advance(Duration.ofSeconds(44));
        watch.tick();
        assertThat(asleep("game-1")).isFalse();

        clock.advance(Duration.ofSeconds(1));
        watch.tick();

        assertThat(asleep("game-1")).isTrue();
        assertThat(backend.server("game-1").orElseThrow().desired().desiredState())
                .isEqualTo(DesiredServer.DesiredState.STOPPED);
    }

    @Test
    void aPlayerResetsTheClock() throws Exception {
        empty("game-1");
        watch.tick();
        clock.advance(Duration.ofSeconds(40));
        players("game-1", 1);
        watch.tick();
        clock.advance(Duration.ofSeconds(10));
        empty("game-1");
        watch.tick();
        clock.advance(Duration.ofSeconds(40));
        watch.tick();

        assertThat(asleep("game-1")).isFalse();
    }

    @Test
    void theGlobalDefaultAppliesAndOffWins() throws Exception {
        empty("survival");
        empty("lobby");
        watch.tick();
        clock.advance(Duration.ofMinutes(10));
        watch.tick();

        assertThat(asleep("survival")).isTrue();
        assertThat(asleep("lobby")).isFalse();
        assertThat(backend.server("lobby").orElseThrow().sleepAfter()).isZero();
    }

    @Test
    void unknownPlayerCountsAndStartingServersAreLeftAlone() throws Exception {
        backend.reportStatus("game-1", RunState.RUNNING, null, new ReportedStats(1, 1, 1, 0, 0));
        watch.tick();
        clock.advance(Duration.ofMinutes(5));
        watch.tick();
        assertThat(asleep("game-1")).isFalse();

        backend.reportStatus("game-1", RunState.STOPPED, null, null);
        watch.tick();
        clock.advance(Duration.ofMinutes(5));
        watch.tick();
        assertThat(asleep("game-1")).isFalse();
    }

    @Test
    void aStartedServerGetsTheFullTimeBeforeSleeping() throws Exception {
        empty("game-1");
        watch.tick();
        clock.advance(Duration.ofSeconds(45));
        watch.tick();
        assertThat(asleep("game-1")).isTrue();

        assertThat(backend.wake("game-1")).isTrue();
        backend.reportStatus("game-1", RunState.STOPPED, null, null);
        watch.tick();
        clock.advance(Duration.ofSeconds(30));
        empty("game-1");
        watch.tick();
        clock.advance(Duration.ofSeconds(30));
        watch.tick();

        assertThat(asleep("game-1")).isFalse();
    }

    @Test
    void proxiesNeverSleep() throws Exception {
        empty("proxy");
        watch.tick();
        clock.advance(Duration.ofHours(1));
        watch.tick();

        assertThat(asleep("proxy")).isFalse();
    }

    private void empty(String name) {
        players(name, 0);
    }

    private void players(String name, int online) {
        backend.reportStatus(name, RunState.RUNNING, null, new ReportedStats(1, 1, 1, online, 20));
    }

    private boolean asleep(String name) {
        return backend.server(name).orElseThrow().definition().asleep();
    }

    private static final class MovingClock extends Clock {
        private Instant now = Instant.parse("2026-12-13T12:00:00Z");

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
