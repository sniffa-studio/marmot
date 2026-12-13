package marmot.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import marmot.domain.container.ImagePins;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MarmotConfigTest {

    @Test
    void anEmptyFileGivesWorkingDefaults() {
        MarmotConfig config = MarmotConfig.parse("");

        assertThat(config.node()).isEqualTo("node-1");
        assertThat(config.dataDir()).isEqualTo(Path.of("/var/lib/marmot"));
        assertThat(config.network()).isEqualTo("marmot");
        assertThat(config.api().host()).isEqualTo("127.0.0.1");
        assertThat(config.api().port()).isEqualTo(8742);
        assertThat(config.api().loopbackOnly()).isTrue();
        assertThat(config.imagePins()).isEqualTo(ImagePins.DEFAULT);
        assertThat(config.servers()).isEmpty();
        assertThat(config.operators()).isEmpty();
        assertThat(config.pruneImages()).isFalse();
        assertThat(config.linkTemplateJars()).isTrue();
    }

    @Test
    void readsEverySection() {
        MarmotConfig config = MarmotConfig.parse("""
                node: box-2
                data-dir: /srv/marmot
                network: games
                sync-interval-seconds: 5
                prune-images: true
                api:
                  listen: 0.0.0.0:9000
                  token-file: /etc/marmot/token
                limits:
                  template-cpus: 1.5
                  static-cpus: 3
                  default-memory-mb: 1024
                  pids: 2048
                image-pins:
                  itzg/minecraft-server: 2026.10.0-java25
                operators:
                  - name: Notch
                    uuid: 069a79f4-44e9-4726-a5be-fca90e38aaf5
                templates:
                  bedwars:
                    version: 1.21.11
                    memory-mb: 3072
                    artifacts: [bedwars-plugin]
                servers:
                  lobby:
                    port: 25566
                    memory-mb: 2048
                    env:
                      MOTD: hello
                  bedwars-1:
                    port: 25567
                    template: bedwars
                    state: stopped
                """);

        assertThat(config.node()).isEqualTo("box-2");
        assertThat(config.dataDir()).isEqualTo(Path.of("/srv/marmot"));
        assertThat(config.serversDir()).isEqualTo(Path.of("/srv/marmot/servers"));
        assertThat(config.paperCacheDir()).isEqualTo(Path.of("/srv/marmot/cache/paper"));
        assertThat(config.network()).isEqualTo("games");
        assertThat(config.syncIntervalSeconds()).isEqualTo(5);
        assertThat(config.pruneImages()).isTrue();
        assertThat(config.api().host()).isEqualTo("0.0.0.0");
        assertThat(config.api().port()).isEqualTo(9000);
        assertThat(config.api().tokenFile()).isEqualTo(Path.of("/etc/marmot/token"));
        assertThat(config.limits().dynamicCpus()).isEqualTo(1.5);
        assertThat(config.limits().staticCpus()).isEqualTo(3);
        assertThat(config.limits().defaultMemoryMb()).isEqualTo(1024);
        assertThat(config.limits().pidsLimit()).isEqualTo(2048);
        assertThat(config.imagePins().tags()).isEqualTo(Map.of("itzg/minecraft-server", "2026.10.0-java25"));
        assertThat(config.operators()).containsExactly(
                new ServerOperator("Notch", "069a79f4-44e9-4726-a5be-fca90e38aaf5"));
        assertThat(config.servers()).containsOnlyKeys("lobby", "bedwars-1");
        assertThat(config.servers().get("lobby").env()).isEqualTo(Map.of("MOTD", "hello"));
        assertThat(config.servers().get("bedwars-1").stopped()).isTrue();
        assertThat(config.templates().get("bedwars").memoryMb()).isEqualTo(3072);
    }

    @Test
    void reachIsAutomaticUnlessSet(@TempDir Path dir) throws Exception {
        Path marker = dir.resolve("dockerenv");

        assertThat(MarmotConfig.parse("").reach()).isEqualTo(ReachMode.AUTO);
        assertThat(ReachMode.AUTO.throughNetwork(marker)).isFalse();
        Files.writeString(marker, "");
        assertThat(ReachMode.AUTO.throughNetwork(marker)).isTrue();
        assertThat(ReachMode.HOST.throughNetwork(marker)).isFalse();
        assertThat(MarmotConfig.parse("reach: network").reach().throughNetwork(dir.resolve("absent"))).isTrue();
        assertThatThrownBy(() -> MarmotConfig.parse("reach: sideways")).hasMessageContaining("sideways");
    }

    @Test
    void imagePinsCanBeSwitchedOff() {
        assertThat(MarmotConfig.parse("image-pins: \"off\"").imagePins()).isEqualTo(ImagePins.NONE);
    }

    @Test
    void aTypoInAKeyIsAnErrorNotIgnored() {
        assertThatThrownBy(() -> MarmotConfig.parse("""
                servers:
                  lobby:
                    port: 25566
                    memmory-mb: 2048
                """)).isInstanceOf(ConfigException.class).hasMessageContaining("memmory-mb");
    }

    @Test
    void aServerNeedsAPort() {
        assertThatThrownBy(() -> MarmotConfig.parse("""
                servers:
                  lobby:
                    version: 1.21.11
                """)).isInstanceOf(ConfigException.class).hasMessageContaining("lobby needs a port");
    }

    @Test
    void twoServersCannotShareAPort() {
        assertThatThrownBy(() -> MarmotConfig.parse("""
                servers:
                  a:
                    port: 25566
                  b:
                    port: 25566
                """)).isInstanceOf(ConfigException.class).hasMessageContaining("port 25566 is used by both a and b");
    }

    @Test
    void aGamePortCannotTakeTheRconPortOfAnother() {
        assertThatThrownBy(() -> MarmotConfig.parse("""
                servers:
                  a:
                    port: 25566
                  b:
                    port: 35566
                """)).isInstanceOf(ConfigException.class).hasMessageContaining("35566");
    }

    @Test
    void anUnknownTemplateIsNamed() {
        assertThatThrownBy(() -> MarmotConfig.parse("""
                servers:
                  a:
                    port: 25566
                    template: skywars
                """)).isInstanceOf(ConfigException.class).hasMessageContaining("skywars");
    }

    @Test
    void serverNamesMustBeUsableAsContainerAndFolderNames() {
        assertThatThrownBy(() -> MarmotConfig.parse("""
                servers:
                  ../etc:
                    port: 25566
                """)).isInstanceOf(ConfigException.class).hasMessageContaining("../etc");
    }

    @Test
    void aStateOtherThanRunningOrStoppedIsRefused() {
        assertThatThrownBy(() -> MarmotConfig.parse("""
                servers:
                  a:
                    port: 25566
                    state: paused
                """)).isInstanceOf(ConfigException.class).hasMessageContaining("paused");
    }

    @Test
    void sleepAfterIsReadFromServerTemplateAndTop() {
        MarmotConfig config = MarmotConfig.parse("""
                sleep-after: 1h30m
                templates:
                  game:
                    sleep-after: 45s
                servers:
                  lobby:
                    port: 25566
                    sleep-after: "off"
                  game-1:
                    port: 25567
                    template: game
                  survival:
                    port: 25568
                  arena:
                    port: 25569
                    template: game
                    sleep-after: 2m
                """);

        assertThat(config.sleepAfterOf(config.servers().get("lobby"))).isZero();
        assertThat(config.sleepAfterOf(config.servers().get("game-1"))).isEqualTo(Duration.ofSeconds(45));
        assertThat(config.sleepAfterOf(config.servers().get("survival"))).isEqualTo(Duration.ofMinutes(90));
        assertThat(config.sleepAfterOf(config.servers().get("arena"))).isEqualTo(Duration.ofMinutes(2));
    }

    @Test
    void aSleepAfterThatIsNotADurationIsRefused() {
        assertThatThrownBy(() -> MarmotConfig.parse("servers:\n  lobby:\n    port: 25566\n    sleep-after: soon\n"))
                .isInstanceOf(ConfigException.class)
                .hasMessageContaining("sleep-after");
        assertThatThrownBy(() -> MarmotConfig.parse("templates:\n  game:\n    sleep-after: 5d\n"))
                .isInstanceOf(ConfigException.class);
    }

    @Test
    void aServerCanStartAsleep() {
        MarmotConfig config = MarmotConfig.parse("servers:\n  game:\n    port: 25566\n    state: asleep\n");

        assertThat(config.servers().get("game").asleep()).isTrue();
        assertThat(config.servers().get("game").stopped()).isTrue();
    }

    @Test
    void environmentVariablesWinOverTheFile(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("marmot.yml");
        Files.writeString(file, "node: from-file\nnetwork: from-file\n");
        Map<String, String> env = Map.of(
                "MARMOT_NODE", "from-env",
                "MARMOT_DATA_DIR", "/data",
                "MARMOT_API_LISTEN", "0.0.0.0:8800",
                "MARMOT_API_TOKEN_FILE", "/run/secrets/marmot");

        MarmotConfig config = MarmotConfig.load(file, env::get);

        assertThat(config.node()).isEqualTo("from-env");
        assertThat(config.network()).isEqualTo("from-file");
        assertThat(config.dataDir()).isEqualTo(Path.of("/data"));
        assertThat(config.api().port()).isEqualTo(8800);
        assertThat(config.api().tokenFile()).isEqualTo(Path.of("/run/secrets/marmot"));
        assertThat(config.source()).isEqualTo(file);
    }

    @Test
    void aMissingDefaultFileStartsWithoutServers(@TempDir Path dir) {
        MarmotConfig config = MarmotConfig.load(dir.resolve("absent.yml"), name -> null);

        assertThat(config.servers()).isEmpty();
        assertThat(config.source()).isNull();
    }

    @Test
    void aMissingFileNamedExplicitlyIsAnError(@TempDir Path dir) {
        Path absent = dir.resolve("absent.yml");

        assertThatThrownBy(() -> MarmotConfig.load(name -> name.equals("MARMOT_CONFIG") ? absent.toString() : null))
                .isInstanceOf(ConfigException.class)
                .hasMessageContaining("not a file");
    }

    @Test
    void theShippedExampleIsValid() throws Exception {
        Path example = Path.of("marmot.example.yml");

        MarmotConfig config = MarmotConfig.load(example, name -> null);

        assertThat(config.servers()).isNotEmpty();
    }
}
