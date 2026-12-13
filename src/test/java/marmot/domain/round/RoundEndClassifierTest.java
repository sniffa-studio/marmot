package marmot.domain.round;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class RoundEndClassifierTest {

    private static final Instant BOOTED = Instant.parse("2026-12-08T06:00:00Z");
    private static final RoundEndClassifier CLASSIFIER = new RoundEndClassifier(BOOTED);

    @Test
    void aCrashIsNoRoundEnd() {
        assertThat(CLASSIFIER.classify(false, BOOTED.plusSeconds(60))).isEmpty();
    }

    @Test
    void aCleanStopAfterBootFinishesTheRound() {
        assertThat(CLASSIFIER.classify(true, BOOTED.plusSeconds(60))).contains(RoundEnd.FINISHED);
    }

    @Test
    void aCleanStopBeforeBootWasTheNodeGoingDown() {
        assertThat(CLASSIFIER.classify(true, BOOTED.minusSeconds(60))).contains(RoundEnd.INTERRUPTED_BY_REBOOT);
    }

    @Test
    void anUnknownStopTimeCountsAsFinished() {
        assertThat(CLASSIFIER.classify(true, null)).contains(RoundEnd.FINISHED);
    }
}
