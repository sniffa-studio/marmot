package marmot.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import marmot.domain.server.DesiredServer;
import org.junit.jupiter.api.Test;

class ServersTest {
    private static final byte[] SECRET = "0123456789abcdef0123456789abcdef".getBytes(StandardCharsets.UTF_8);

    @Test
    void aPlainServerGetsTheDefaultsOfTheImage() {
        DesiredServer lobby = desired("lobby", "servers:\n  lobby:\n    port: 25566\n");

        assertThat(lobby.image()).isEqualTo("itzg/minecraft-server");
        assertThat(lobby.serverType()).isEqualTo("PAPER");
        assertThat(lobby.version()).isEqualTo("LATEST");
        assertThat(lobby.containerName()).isEqualTo("lobby");
        assertThat(lobby.port()).isEqualTo(25566);
        assertThat(lobby.rconPort()).isEqualTo(35566);
        assertThat(lobby.rconPassword()).hasSize(32);
        assertThat(lobby.proxy()).isFalse();
        assertThat(lobby.exposed()).isFalse();
        assertThat(lobby.isDynamic()).isFalse();
        assertThat(lobby.desiredState()).isEqualTo(DesiredServer.DesiredState.RUNNING);
    }

    @Test
    void aVelocityServerIsAProxyOnTheProxyImage() {
        DesiredServer proxy = desired("proxy", "servers:\n  proxy:\n    port: 25565\n    type: velocity\n");

        assertThat(proxy.proxy()).isTrue();
        assertThat(proxy.serverType()).isEqualTo("VELOCITY");
        assertThat(proxy.image()).isEqualTo("itzg/mc-proxy");
    }

    @Test
    void aServerFromATemplateTakesTheTemplateAndOverridesIt() {
        DesiredServer round = desired("bedwars-1", """
                templates:
                  bedwars:
                    version: 1.21.11
                    memory-mb: 3072
                    env:
                      MODE: solo
                      DIFFICULTY: easy
                    layers: [paper-base]
                    artifacts: [bedwars-plugin]
                    maps: [castle, forest]
                    map-mode: random
                servers:
                  bedwars-1:
                    port: 25567
                    template: bedwars
                    env:
                      MODE: duos
                """);

        assertThat(round.isDynamic()).isTrue();
        assertThat(round.template()).isEqualTo("bedwars");
        assertThat(round.version()).isEqualTo("1.21.11");
        assertThat(round.memoryMb()).isEqualTo(3072);
        assertThat(round.extraEnv()).isEqualTo(Map.of("MODE", "duos", "DIFFICULTY", "easy"));
        assertThat(round.templateLayers()).isEqualTo(List.of("paper-base"));
        assertThat(round.templateArtifacts()).isEqualTo(List.of("bedwars-plugin"));
        assertThat(round.templateMaps()).isEqualTo(List.of("castle", "forest"));
        assertThat(round.templateMapMode()).isEqualTo("random");
    }

    @Test
    void rconCanBeSwitchedOffOrMoved() {
        DesiredServer off = desired("a", "servers:\n  a:\n    port: 25566\n    rcon: false\n");
        DesiredServer moved = desired("a", "servers:\n  a:\n    port: 25566\n    rcon-port: 27000\n");

        assertThat(off.rconPort()).isZero();
        assertThat(off.rconPassword()).isEmpty();
        assertThat(off.hasRcon()).isFalse();
        assertThat(moved.rconPort()).isEqualTo(27000);
    }

    @Test
    void aHighPortGetsItsRconPortBelowIt() {
        assertThat(desired("a", "servers:\n  a:\n    port: 60000\n").rconPort()).isEqualTo(50000);
    }

    @Test
    void theRconPasswordIsStablePerServerAndDiffersBetweenServers() {
        assertThat(Servers.rconPassword(SECRET, "a")).isEqualTo(Servers.rconPassword(SECRET, "a"));
        assertThat(Servers.rconPassword(SECRET, "a")).isNotEqualTo(Servers.rconPassword(SECRET, "b"));
    }

    @Test
    void anExposedServerIsMarked() {
        assertThat(desired("a", "servers:\n  a:\n    port: 25565\n    exposed: true\n").exposed()).isTrue();
    }

    private static DesiredServer desired(String name, String yaml) {
        MarmotConfig config = MarmotConfig.parse(yaml);
        return Servers.toDesired(name, config.servers().get(name), config.templates(), SECRET);
    }
}
