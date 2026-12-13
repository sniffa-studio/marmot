package marmot.domain.health;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class StartupWindowTest {

    @ParameterizedTest
    @CsvSource({"0, false", "8, false", "9, true", "12, true"})
    void nineTicksWithoutAnAnswerEndTheStartup(int waited, boolean exhausted) {
        assertThat(StartupWindow.DEFAULT.exhausted(waited)).isEqualTo(exhausted);
    }
}
