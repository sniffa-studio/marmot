package marmot.velocity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SettingsTest {
    @TempDir
    Path folder;

    @Test
    void writesAndReadsTheDefaultFile() throws Exception {
        Settings settings = Settings.load(folder, name -> null);

        assertThat(Files.exists(folder.resolve("config.yml"))).isTrue();
        assertThat(settings.url().toString()).isEqualTo("http://127.0.0.1:8742");
        assertThat(settings.pollInterval()).isEqualTo(Duration.ofSeconds(5));
        assertThat(settings.wakeTimeout()).isEqualTo(Duration.ofMinutes(3));
        assertThat(settings.address()).isEqualTo(AddressMode.NETWORK);
        assertThat(settings.holdOn()).isNull();
        assertThat(settings.token()).isNull();
        assertThat(settings.messages().starting()).contains("<server>");
    }

    @Test
    void readsTheTokenFileAndLetsTheEnvironmentWin() throws Exception {
        Files.writeString(folder.resolve("token"), "secret-from-file\n");
        String yaml = """
                marmot:
                  url: http://marmot:8742/
                  token-file: token
                poll-interval: 2s
                address: host
                hold-on: lobby
                wake-timeout: 1m30s
                groups:
                  minigames: game
                messages:
                  gave-up: "<red>nope"
                """;

        Settings settings = Settings.parse(yaml, folder, name -> null);
        assertThat(settings.url().toString()).isEqualTo("http://marmot:8742");
        assertThat(settings.token()).isEqualTo("secret-from-file");
        assertThat(settings.pollInterval()).isEqualTo(Duration.ofSeconds(2));
        assertThat(settings.address()).isEqualTo(AddressMode.HOST);
        assertThat(settings.holdOn()).isEqualTo("lobby");
        assertThat(settings.wakeTimeout()).isEqualTo(Duration.ofSeconds(90));
        assertThat(settings.groups()).isEqualTo(Map.of("minigames", "game"));
        assertThat(settings.messages().gaveUp()).isEqualTo("<red>nope");
        assertThat(settings.messages().refused()).contains("could not be started");

        Settings fromEnv = Settings.parse(yaml, folder,
                name -> switch (name) {
                    case "MARMOT_URL" -> "http://other:1";
                    case "MARMOT_TOKEN" -> "from-env";
                    default -> null;
                });
        assertThat(fromEnv.url().toString()).isEqualTo("http://other:1");
        assertThat(fromEnv.token()).isEqualTo("from-env");
    }

    @Test
    void badValuesAreNamed() {
        assertThatThrownBy(() -> Settings.parse("poll-interval: soon\n", folder, name -> null))
                .hasMessageContaining("soon");
        assertThatThrownBy(() -> Settings.parse("address: lan\n", folder, name -> null))
                .hasMessageContaining("lan");
    }
}
