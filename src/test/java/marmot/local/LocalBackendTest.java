package marmot.local;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import marmot.application.port.backend.DesiredStateSource;
import marmot.config.MarmotConfig;
import marmot.config.ServerDefinition;
import marmot.domain.command.PendingCommand;
import marmot.domain.server.DesiredServer;
import marmot.domain.status.ReportedStats;
import marmot.domain.status.RunState;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class LocalBackendTest {
    private static final byte[] SECRET = "0123456789abcdef0123456789abcdef".getBytes(StandardCharsets.UTF_8);

    @TempDir
    Path dir;

    private Path file;
    private final List<String> changes = new ArrayList<>();
    private final List<PendingCommand> pushed = new ArrayList<>();

    @BeforeEach
    void writeConfig() throws Exception {
        file = dir.resolve("marmot.yml");
        Files.writeString(file, """
                templates:
                  minigame:
                    version: 1.21.11
                servers:
                  lobby:
                    port: 25566
                """);
    }

    @Test
    void serversComeFromTheFileAndFromTheApi() throws Exception {
        LocalBackend backend = backend();

        backend.create("survival", definition(25568));

        assertThat(backend.discoverServers("node-1"))
                .extracting(DesiredServer::id)
                .containsExactly("lobby", "survival");
        assertThat(backend.server("lobby").orElseThrow().origin()).isEqualTo(ServerView.Origin.CONFIG);
        assertThat(backend.server("survival").orElseThrow().origin()).isEqualTo(ServerView.Origin.API);
        assertThat(changes).containsExactly("survival:created");
    }

    @Test
    void createdServersSurviveARestart() throws Exception {
        backend().create("survival", definition(25568));

        LocalBackend again = backend();

        assertThat(again.server("survival")).isPresent();
        assertThat(again.server("survival").orElseThrow().desired().port()).isEqualTo(25568);
    }

    @Test
    void aNameOrPortThatIsTakenIsAConflict() throws Exception {
        LocalBackend backend = backend();

        assertThatThrownBy(() -> backend.create("lobby", definition(25600)))
                .isInstanceOfSatisfying(LocalProblem.class, e -> assertThat(e.kind())
                        .isEqualTo(LocalProblem.Kind.CONFLICT));
        assertThatThrownBy(() -> backend.create("other", definition(25566)))
                .isInstanceOfSatisfying(LocalProblem.class, e -> assertThat(e.kind())
                        .isEqualTo(LocalProblem.Kind.CONFLICT));
        assertThatThrownBy(() -> backend.create("other", definition(35566)))
                .isInstanceOfSatisfying(LocalProblem.class, e -> assertThat(e.kind())
                        .isEqualTo(LocalProblem.Kind.CONFLICT));
    }

    @Test
    void anInvalidServerIsRefusedWithTheReason() throws Exception {
        LocalBackend backend = backend();

        assertThatThrownBy(() -> backend.create("Bad Name", definition(25600)))
                .isInstanceOfSatisfying(LocalProblem.class, e -> assertThat(e.kind())
                        .isEqualTo(LocalProblem.Kind.INVALID));
        assertThatThrownBy(() -> backend.create("x", definition(null)))
                .hasMessageContaining("needs a port");
        assertThatThrownBy(() -> backend.create("x", templated(25600, "skywars")))
                .hasMessageContaining("skywars");
    }

    @Test
    void stoppingAServerFromTheFileIsKeptUntilItLeavesTheFile() throws Exception {
        LocalBackend backend = backend();

        backend.update("lobby", new ServerStore.Change(ServerDefinition.STOPPED, null, null));

        assertThat(backend().server("lobby").orElseThrow().desired().desiredState())
                .isEqualTo(DesiredServer.DesiredState.STOPPED);
        assertThat(changes).containsExactly("lobby:updated");
    }

    @Test
    void aServerFromTheFileCannotBeDeletedThroughTheApi() throws Exception {
        LocalBackend backend = backend();

        assertThatThrownBy(() -> backend.delete("lobby"))
                .isInstanceOfSatisfying(LocalProblem.class, e -> assertThat(e.kind())
                        .isEqualTo(LocalProblem.Kind.CONFLICT));
    }

    @Test
    void deletingAnApiServerRemovesItFromTheDesiredState() throws Exception {
        LocalBackend backend = backend();
        backend.create("survival", definition(25568));

        backend.delete("survival");

        assertThat(backend.discoverServers("node-1")).extracting(DesiredServer::id).containsExactly("lobby");
        assertThatThrownBy(() -> backend.delete("survival"))
                .isInstanceOfSatisfying(LocalProblem.class, e -> assertThat(e.kind())
                        .isEqualTo(LocalProblem.Kind.NOT_FOUND));
    }

    @Test
    void wakingStartsAStoppedServerOnlyOnce() throws Exception {
        LocalBackend backend = backend();
        backend.update("lobby", new ServerStore.Change(ServerDefinition.STOPPED, null, null));

        assertThat(backend.wake("lobby")).isTrue();
        assertThat(backend.wake("lobby")).isFalse();
        assertThat(backend.server("lobby").orElseThrow().desired().desiredState())
                .isEqualTo(DesiredServer.DesiredState.RUNNING);
        assertThatThrownBy(() -> backend.wake("nope")).isInstanceOf(LocalProblem.class);
    }

    @Test
    void aCommandIsPushedAndItsAnswerReachesTheCaller() throws Exception {
        LocalBackend backend = backend();

        CompletableFuture<LocalBackend.CommandOutcome> outcome =
                backend.submit("lobby", PendingCommand.Type.EXECUTE, "list", Map.of());

        assertThat(pushed).hasSize(1);
        PendingCommand command = pushed.get(0);
        assertThat(command.serverId()).isEqualTo("lobby");
        assertThat(command.commandText()).isEqualTo("list");
        assertThat(backend.listPendingCommands("node-1")).containsExactly(command);

        backend.completeCommand(command.id(), true, "There are 0 of a max of 20 players online", null);

        assertThat(outcome).isCompletedWithValue(
                new LocalBackend.CommandOutcome(true, "There are 0 of a max of 20 players online", null));
        assertThat(backend.listPendingCommands("node-1")).isEmpty();
    }

    @Test
    void aCommandForAnUnknownServerIsRefusedBeforeItIsQueued() throws Exception {
        LocalBackend backend = backend();

        assertThatThrownBy(() -> backend.submit("nope", PendingCommand.Type.EXECUTE, "list", Map.of()))
                .isInstanceOf(LocalProblem.class);
        assertThat(pushed).isEmpty();
    }

    @Test
    void reportsShowUpOnTheServer() throws Exception {
        LocalBackend backend = backend();
        ReportedStats stats = new ReportedStats(12.5, 900, 2048, 3, 20);

        backend.reportStatus("lobby", RunState.RUNNING, "up", stats);

        ServerView view = backend.server("lobby").orElseThrow();
        assertThat(view.state()).isEqualTo(RunState.RUNNING);
        assertThat(view.message()).isEqualTo("up");
        assertThat(view.stats()).isEqualTo(stats);
        assertThat(view.reportedAt()).isEqualTo(Instant.EPOCH);

        backend.reportStatus("lobby", RunState.STOPPED, null, null);
        assertThat(backend.server("lobby").orElseThrow().stats()).isNull();
    }

    @Test
    void aServerJustWokenIsStartingUntilItIsReportedAgain() throws Exception {
        LocalBackend backend = backend();
        backend.reportStatus("lobby", RunState.RUNNING, null, null);
        assertThat(backend.server("lobby").orElseThrow().status()).isEqualTo(ServerView.RUNNING);

        backend.sleep("lobby", "empty");
        assertThat(backend.server("lobby").orElseThrow().status()).isEqualTo(ServerView.STOPPING);

        backend.wake("lobby");
        assertThat(backend.server("lobby").orElseThrow().status()).isEqualTo(ServerView.STARTING);

        backend.reportStatus("lobby", RunState.RUNNING, null, null);
        assertThat(backend.server("lobby").orElseThrow().status()).isEqualTo(ServerView.RUNNING);
    }

    @Test
    void aServerPutToSleepIsStoppingUntilItIsReportedStopped() throws Exception {
        LocalBackend backend = backend();
        backend.reportStatus("lobby", RunState.RUNNING, null, null);

        backend.sleep("lobby", "empty");
        backend.reportStatus("lobby", RunState.RUNNING, null, null);
        assertThat(backend.server("lobby").orElseThrow().status()).isEqualTo(ServerView.STOPPING);

        backend.reportStatus("lobby", RunState.STOPPED, null, null);
        assertThat(backend.server("lobby").orElseThrow().status()).isEqualTo(ServerView.STOPPED);
    }

    @Test
    void aStoppedReportFromBeforeTheWakeDoesNotCountAsRunning() throws Exception {
        LocalBackend backend = backend();
        backend.update("lobby", new ServerStore.Change(ServerDefinition.STOPPED, null, null));
        backend.reportStatus("lobby", RunState.STOPPED, null, null);
        assertThat(backend.server("lobby").orElseThrow().status()).isEqualTo(ServerView.STOPPED);

        backend.wake("lobby");
        backend.reportStatus("lobby", RunState.STOPPED, null, null);
        assertThat(backend.server("lobby").orElseThrow().status()).isEqualTo(ServerView.STARTING);
    }

    @Test
    void aServerNobodyReportedYetIsStartingOrStopped() throws Exception {
        LocalBackend backend = backend();
        assertThat(backend.server("lobby").orElseThrow().status()).isEqualTo(ServerView.STARTING);

        backend.update("lobby", new ServerStore.Change(ServerDefinition.STOPPED, null, null));
        backend.reportStatus("lobby", RunState.STOPPED, null, null);
        assertThat(backend.server("lobby").orElseThrow().status()).isEqualTo(ServerView.STOPPED);
    }

    @Test
    void aFailedServerIsFailed() throws Exception {
        LocalBackend backend = backend();
        backend.reportStatus("lobby", RunState.FAILED, "crash loop", null);
        assertThat(backend.server("lobby").orElseThrow().status()).isEqualTo(ServerView.FAILED);
    }

    @Test
    void aChangedFileIsPickedUpAndAnnounced() throws Exception {
        LocalBackend backend = backend();
        backend.update("lobby", new ServerStore.Change(ServerDefinition.STOPPED, null, null));
        Files.writeString(file, """
                servers:
                  hub:
                    port: 25570
                """);
        Files.setLastModifiedTime(file, FileTime.from(Instant.now().plusSeconds(5)));

        backend.pollConfig();

        assertThat(backend.discoverServers("node-1")).extracting(DesiredServer::id).containsExactly("hub");
        assertThat(changes).contains("*:configuration file changed");
        Files.writeString(file, "servers:\n  lobby:\n    port: 25566\n");
        Files.setLastModifiedTime(file, FileTime.from(Instant.now().plusSeconds(10)));
        backend.pollConfig();
        assertThat(backend.server("lobby").orElseThrow().desired().desiredState())
                .isEqualTo(DesiredServer.DesiredState.RUNNING);
    }

    @Test
    void aBrokenFileKeepsTheLastGoodOne() throws Exception {
        LocalBackend backend = backend();
        Files.writeString(file, "servers:\n  lobby:\n    prot: 1\n");
        Files.setLastModifiedTime(file, FileTime.from(Instant.now().plusSeconds(5)));

        backend.pollConfig();

        assertThat(backend.discoverServers("node-1")).extracting(DesiredServer::id).containsExactly("lobby");
        assertThat(changes).isEmpty();
    }

    private LocalBackend backend() throws Exception {
        MarmotConfig config = MarmotConfig.load(file, name -> null);
        LocalBackend backend = new LocalBackend(
                new ConfigSource(config, path -> MarmotConfig.load(path, name -> null)),
                new ServerStore(dir.resolve("state/servers.json")),
                SECRET,
                Clock.fixed(Instant.EPOCH, java.time.ZoneOffset.UTC));
        backend.watchServerChanges("node-1", new DesiredStateSource.ServerChangeListener() {
            @Override
            public void onChanged(String serverId, String reason) {
                changes.add(serverId + ":" + reason);
            }

            @Override
            public void onClosed(@Nullable Throwable error) {}
        });
        backend.watchCommands("node-1", new marmot.application.port.backend.CommandSource.CommandListener() {
            @Override
            public void onCommand(PendingCommand command) {
                pushed.add(command);
            }

            @Override
            public void onClosed(@Nullable Throwable error) {}
        });
        return backend;
    }

    private static ServerDefinition definition(@Nullable Integer port) {
        return new ServerDefinition(null, null, null, port, null, null, null, null, null, null, null, null, null);
    }

    private static ServerDefinition templated(int port, String template) {
        return new ServerDefinition(null, null, null, port, null, null, null, null, null, null, template, null, null);
    }
}
