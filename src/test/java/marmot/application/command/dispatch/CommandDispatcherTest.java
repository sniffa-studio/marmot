package marmot.application.command.dispatch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import marmot.backend.KnownServers;
import marmot.concurrency.KeyedLanes;
import marmot.domain.command.PendingCommand;
import marmot.fake.FakeAgentBackendClient;

class CommandDispatcherTest {
    private final FakeAgentBackendClient backend = new FakeAgentBackendClient();
    private final RecentCommands recent = new RecentCommands(10);

    private CommandDispatcher dispatcher(List<NodeCommandHandler> nodeHandlers) {
        return new CommandDispatcher(
                backend,
                "node-1",
                new KnownServers(backend, "node-1"),
                KeyedLanes.inline(),
                recent,
                new CommandCompletion(backend, recent, Duration.ZERO, e -> false),
                e -> false,
                List.of(),
                nodeHandlers);
    }

    private static NodeCommandHandler answering(PendingCommand.Type type, String answer) {
        return new NodeCommandHandler() {
            @Override
            public Set<PendingCommand.Type> types() {
                return Set.of(type);
            }

            @Override
            public CommandResult handle(PendingCommand command) {
                return CommandResult.ok(answer);
            }
        };
    }

    @Test
    void routesACommandToTheHandlerForItsType() {
        CommandDispatcher dispatcher = dispatcher(List.of(answering(PendingCommand.Type.STATS, "done")));

        dispatcher.dispatch(new PendingCommand("cmd1", "", PendingCommand.Type.STATS, ""));

        assertThat(backend.completed)
                .containsEntry("cmd1", new FakeAgentBackendClient.CompletedCommand(true, "done", null));
    }

    @Test
    void aTypeWithoutHandlerIsFailedNotIgnored() {
        CommandDispatcher dispatcher = dispatcher(List.of());

        dispatcher.dispatch(new PendingCommand("cmd1", "", PendingCommand.Type.STATS, ""));

        assertThat(backend.completed)
                .containsEntry("cmd1", new FakeAgentBackendClient.CompletedCommand(false, "unsupported command", null));
    }

    @Test
    void twoHandlersForOneTypeAreRejected() {
        assertThatThrownBy(() -> dispatcher(List.of(
                        answering(PendingCommand.Type.STATS, "a"),
                        answering(PendingCommand.Type.STATS, "b"))))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
