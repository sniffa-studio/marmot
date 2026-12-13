package marmot.domain.health;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class CrashLoopRuleTest {

    @ParameterizedTest
    @CsvSource({"0, false", "4, false", "5, true", "9, true"})
    void fiveRestartsAreACrashLoop(int restarts, boolean looping) {
        assertThat(CrashLoopRule.DEFAULT.crashLooping(restarts)).isEqualTo(looping);
    }

    @Test
    void theWindowIsFifteenMinutes() {
        assertThat(CrashLoopRule.DEFAULT.window()).isEqualTo(Duration.ofMinutes(15));
    }

    @Test
    void theDetailNamesCountAndThreshold() {
        assertThat(CrashLoopRule.DEFAULT.describe(6)).isEqualTo("6 restarts (threshold 5)");
    }
}
