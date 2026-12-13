package marmot.sdk;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import marmot.sdk.model.CreateServer;
import marmot.sdk.model.DiscoveredState;
import marmot.sdk.model.Server;
import marmot.sdk.model.ServerOrigin;
import marmot.sdk.model.ServerStatus;
import marmot.sdk.model.State;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class MarmotTest {
    private static TestServer server;
    private static Marmot marmot;

    @BeforeAll
    static void start() throws Exception {
        server = TestServer.start();
        marmot = Marmot.connect(server.url(), TestServer.TOKEN);
    }

    @AfterAll
    static void stop() throws Exception {
        server.close();
    }

    @Test
    void listsTheServersFromTheConfigurationFile() {
        assertThat(marmot.healthy()).isTrue();
        assertThat(marmot.servers().list())
                .anySatisfy(found -> {
                    assertThat(found.name()).isEqualTo("lobby");
                    assertThat(found.origin()).isEqualTo(ServerOrigin.CONFIG);
                    assertThat(found.port()).isEqualTo(25566);
                });
    }

    @Test
    void createsChangesAndDeletesAServer() {
        Server created = marmot.servers().create(CreateServer.builder()
                .name("java-game-1")
                .port(25601)
                .template("game")
                .build());
        assertThat(created.origin()).isEqualTo(ServerOrigin.API);
        assertThat(created.desiredState()).isEqualTo(State.RUNNING);
        assertThat(created.sleepAfterSeconds()).isEqualTo(300);

        ServerHandle game = marmot.server("java-game-1");
        Server running = game.awaitRunning(Duration.ofSeconds(10));
        assertThat(running.status()).isEqualTo(ServerStatus.RUNNING);
        assertThat(running.players().max()).isEqualTo(20);

        assertThat(game.sleepAfter("10m").sleepAfterSeconds()).isEqualTo(600);
        assertThat(game.sleepAfter("off").sleepAfterSeconds()).isZero();

        game.delete();
        assertThatThrownBy(game::get).isInstanceOf(MarmotException.NotFound.class);
    }

    @Test
    void aServerWokenRightAfterSleepingIsStartingUntilItRuns() {
        marmot.servers().create(CreateServer.builder().name("java-nap").port(25603).build());
        ServerHandle nap = marmot.server("java-nap");
        nap.awaitRunning(Duration.ofSeconds(10));

        assertThat(nap.sleep().status()).isEqualTo(ServerStatus.STOPPING);
        assertThat(nap.start().status()).isEqualTo(ServerStatus.STARTING);
        assertThat(nap.get().status()).isNotEqualTo(ServerStatus.RUNNING);
        assertThat(nap.awaitRunning(Duration.ofSeconds(10)).status()).isEqualTo(ServerStatus.RUNNING);
        nap.delete();
    }

    @Test
    void runsCommandsAndReadsTheConsole() {
        marmot.servers().create(CreateServer.builder().name("java-cmd").port(25602).build());
        ServerHandle cmd = marmot.server("java-cmd");
        cmd.awaitRunning(Duration.ofSeconds(10));

        assertThat(cmd.command("list").output()).contains("players online");
        assertThat(cmd.console(2)).hasSize(2).last().asString().contains("Done");
        assertThat(cmd.restart().success()).isTrue();

        cmd.stop();
        assertThat(cmd.command("list").success()).isFalse();
        cmd.delete();
    }

    @Test
    void wakesASleepingServer() {
        marmot.servers().create(CreateServer.builder()
                .name("java-sleepy")
                .port(25603)
                .state(State.ASLEEP)
                .build());
        ServerHandle sleepy = marmot.server("java-sleepy");
        assertThat(sleepy.get().desiredState()).isEqualTo(State.ASLEEP);

        assertThat(sleepy.wake().starting()).isTrue();
        assertThat(sleepy.wake().starting()).isFalse();
        assertThat(sleepy.get().desiredState()).isEqualTo(State.RUNNING);

        assertThat(sleepy.sleep().desiredState()).isEqualTo(State.ASLEEP);
        assertThat(marmot.discovery().servers())
                .anySatisfy(found -> {
                    assertThat(found.name()).isEqualTo("java-sleepy");
                    assertThat(found.state()).isEqualTo(DiscoveredState.ASLEEP);
                });
        sleepy.delete();
    }

    @Test
    void reportsErrorsWithTheirStatus() {
        assertThatThrownBy(() -> marmot.server("nope").get())
                .isInstanceOf(MarmotException.NotFound.class)
                .hasMessageContaining("nope");
        assertThatThrownBy(() -> marmot.wake("nope")).isInstanceOf(MarmotException.NotFound.class);
        assertThatThrownBy(() -> marmot.server("lobby").sleepAfter("soon"))
                .isInstanceOf(MarmotException.InvalidRequest.class)
                .hasMessageContaining("sleep-after");
        assertThatThrownBy(() -> marmot.servers().create(CreateServer.builder().name("lobby").port(26000).build()))
                .isInstanceOf(MarmotException.Conflict.class);
        assertThatThrownBy(() -> CreateServer.builder().name("x").build())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("port");
    }

    @Test
    void refusesAWrongToken() {
        Marmot stranger = Marmot.connect(server.url(), "wrong");
        assertThatThrownBy(stranger::node)
                .isInstanceOf(MarmotException.Unauthorized.class)
                .satisfies(error -> assertThat(((MarmotException) error).status()).isEqualTo(401));
        assertThat(stranger.healthy()).isTrue();
    }

    @Test
    void readsTheNode() {
        assertThat(marmot.node().templates()).contains("game");
    }

    @Test
    void cannotReachAMissingMarmot() {
        Marmot gone = Marmot.builder("http://127.0.0.1:1").token("x").timeout(Duration.ofSeconds(2)).build();
        assertThatThrownBy(gone::node).isInstanceOf(MarmotException.class).hasMessageContaining("could not reach");
        assertThat(gone.healthy()).isFalse();
    }
}
