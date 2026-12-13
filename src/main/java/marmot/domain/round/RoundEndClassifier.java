package marmot.domain.round;

import java.time.Instant;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

public record RoundEndClassifier(Instant bootedAt) {

    public Optional<RoundEnd> classify(boolean stoppedCleanly, @Nullable Instant finishedAt) {
        if (!stoppedCleanly) {
            return Optional.empty();
        }
        if (finishedAt != null && finishedAt.isBefore(bootedAt)) {
            return Optional.of(RoundEnd.INTERRUPTED_BY_REBOOT);
        }
        return Optional.of(RoundEnd.FINISHED);
    }
}
