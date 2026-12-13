package marmot.concurrency;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

class KeyedLanesTest {
    private final Logger logger = (Logger) LoggerFactory.getLogger(KeyedLanes.class);
    private final ListAppender<ILoggingEvent> logs = new ListAppender<>();
    private final AtomicLong clock = new AtomicLong();

    @BeforeEach
    void listen() {
        logs.start();
        logger.addAppender(logs);
    }

    @AfterEach
    void stopListening() {
        logger.detachAppender(logs);
    }

    @Test
    void workThatRunsForMoreThanFifteenMinutesIsWarnedAboutOnce() throws Exception {
        KeyedLanes workers = KeyedLanes.parallel(clock::get);
        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch finished = new CountDownLatch(1);

        assertTrue(workers.submit("race-1", () -> {
            await(release, 30);
            finished.countDown();
        }));
        clock.addAndGet(Duration.ofMinutes(14).toNanos());
        assertFalse(workers.submit("race-1", () -> {}));
        assertEquals(0, workers.stuckCount());
        assertEquals(0, logged(Level.WARN).size());

        clock.addAndGet(Duration.ofMinutes(2).toNanos());
        assertFalse(workers.submit("race-1", () -> {}));
        assertFalse(workers.submit("race-1", () -> {}));
        assertEquals(1, workers.busyCount());
        assertEquals(1, workers.stuckCount());
        assertEquals(3, workers.skippedCount());
        List<ILoggingEvent> warnings = logged(Level.WARN);
        assertEquals(1, warnings.size(), warnings.toString());
        assertTrue(warnings.get(0).getFormattedMessage().contains("race-1"));

        release.countDown();
        assertTrue(finished.await(5, TimeUnit.SECONDS));
        waitUntilFree(workers, "race-1");
        assertEquals(0, workers.busyCount());
        assertEquals(0, workers.stuckCount());
    }

    @Test
    void skippedWorkIsLoggedAtMostOnceAMinute() throws Exception {
        KeyedLanes workers = KeyedLanes.parallel(clock::get);
        CountDownLatch release = new CountDownLatch(1);

        workers.submit("race-1", () -> await(release, 30));
        for (int i = 0; i < 4; i++) {
            clock.addAndGet(Duration.ofSeconds(15).toNanos());
            workers.submit("race-1", () -> {});
        }
        assertEquals(1, logged(Level.INFO).size());

        clock.addAndGet(Duration.ofSeconds(15).toNanos());
        workers.submit("race-1", () -> {});
        assertEquals(2, logged(Level.INFO).size());
        assertEquals(5, workers.skippedCount());

        release.countDown();
        waitUntilFree(workers, "race-1");
    }

    @Test
    void aSlowServerDoesNotHoldUpTheOthers() throws Exception {
        KeyedLanes workers = KeyedLanes.parallel();
        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch otherDone = new CountDownLatch(1);

        workers.submit("big-map", () -> await(release));
        workers.submit("lobby-1", otherDone::countDown);

        assertTrue(otherDone.await(5, TimeUnit.SECONDS), "the lobby waited for the big map");
        release.countDown();
    }

    @Test
    void aServerIsNeverWorkedOnTwiceAtOnce() throws Exception {
        KeyedLanes workers = KeyedLanes.parallel();
        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch finished = new CountDownLatch(1);
        AtomicInteger runs = new AtomicInteger();

        assertTrue(workers.submit("race-1", () -> {
            runs.incrementAndGet();
            await(release);
            finished.countDown();
        }));
        assertFalse(workers.submit("race-1", runs::incrementAndGet), "a second round of work was let in");
        assertTrue(workers.isBusy("race-1"));

        release.countDown();
        assertTrue(finished.await(5, TimeUnit.SECONDS));
        waitUntilFree(workers, "race-1");
        assertTrue(workers.submit("race-1", runs::incrementAndGet));
        waitUntilFree(workers, "race-1");
        assertTrue(runs.get() == 2);
    }

    @Test
    void aFailingServerFreesItsSlot() {
        KeyedLanes workers = KeyedLanes.inline();

        workers.submit("race-1", () -> {
            throw new IllegalStateException("boom");
        });

        assertFalse(workers.isBusy("race-1"));
    }

    private List<ILoggingEvent> logged(Level level) {
        return logs.list.stream().filter(event -> event.getLevel() == level).toList();
    }

    private static void await(CountDownLatch latch) {
        await(latch, 5);
    }

    private static void await(CountDownLatch latch, int seconds) {
        try {
            latch.await(seconds, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static void waitUntilFree(KeyedLanes workers, String server) throws InterruptedException {
        Awaitility.await().atMost(Duration.ofSeconds(5)).until(() -> !workers.isBusy(server));
    }

    @Test
    void aRequestWhileBusyRunsOnceTheCurrentWorkEnds() {
        KeyedLanes lanes = KeyedLanes.inline();
        java.util.List<String> ran = new java.util.ArrayList<>();

        lanes.submit("server-1", () -> {
            ran.add("tick");
            lanes.request("server-1", () -> ran.add("first event"));
            lanes.request("server-1", () -> ran.add("second event"));
        });

        assertThat(ran).containsExactly("tick", "second event");
        assertThat(lanes.busyCount()).isZero();
    }

    @Test
    void aRequestOnAnIdleLaneRunsRightAway() {
        KeyedLanes lanes = KeyedLanes.inline();
        java.util.List<String> ran = new java.util.ArrayList<>();

        lanes.request("server-1", () -> ran.add("event"));

        assertThat(ran).containsExactly("event");
    }

    @Test
    void parallelRequestsWhileBusyCollapseIntoOneFollowUp() throws Exception {
        KeyedLanes lanes = KeyedLanes.parallel();
        java.util.concurrent.CountDownLatch release = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.CountDownLatch followed = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.atomic.AtomicInteger followUps = new java.util.concurrent.atomic.AtomicInteger();

        lanes.submit("server-1", () -> {
            try {
                release.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        for (int i = 0; i < 5; i++) {
            lanes.request("server-1", () -> {
                followUps.incrementAndGet();
                followed.countDown();
            });
        }
        release.countDown();

        assertThat(followed.await(5, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
        Thread.sleep(100);
        assertThat(followUps.get()).isEqualTo(1);
    }
}
