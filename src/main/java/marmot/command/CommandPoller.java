package marmot.command;

import java.time.Duration;
import java.util.List;
import java.util.function.Predicate;
import marmot.adapter.rcon.RconPlayerCounter;
import marmot.application.command.dispatch.CommandCompletion;
import marmot.application.command.dispatch.CommandDispatcher;
import marmot.application.command.dispatch.RecentCommands;
import marmot.application.command.handler.ConsoleTailHandler;
import marmot.application.command.handler.ExecuteHandler;
import marmot.application.command.handler.RestartHandler;
import marmot.application.command.handler.StatsHandler;
import marmot.application.port.runtime.ContainerRuntime;
import marmot.application.port.runtime.RconConnector;
import marmot.backend.AgentBackendClient;
import marmot.backend.KnownServers;
import marmot.concurrency.KeyedLanes;
import marmot.domain.command.PendingCommand;
import marmot.drain.GracefulStop;
import marmot.files.directory.ServerDirectories;

public final class CommandPoller {
    private static final int REMEMBERED_COMMANDS = 500;
    private static final Duration DRAIN_WARNING = Duration.ofSeconds(10);
    private static final Duration COMPLETE_RETRY_DELAY = Duration.ofSeconds(1);

    private final RecentCommands recent = new RecentCommands(REMEMBERED_COMMANDS);
    private final CommandDispatcher dispatcher;

    CommandPoller(
            AgentBackendClient backend,
            ContainerRuntime docker,
            RconConnector rconConnector,
            String nodeId,
            ServerDirectories directories) {
        this(backend, docker, rconConnector, nodeId, new KnownServers(backend, nodeId), KeyedLanes.inline());
    }

    CommandPoller(
            AgentBackendClient backend,
            ContainerRuntime docker,
            RconConnector rconConnector,
            String nodeId,
            ServerDirectories directories,
            KeyedLanes workers,
            Duration completeRetryDelay) {
        this(backend, docker, rconConnector, nodeId, new KnownServers(backend, nodeId), workers, completeRetryDelay);
    }

    public CommandPoller(
            AgentBackendClient backend,
            ContainerRuntime docker,
            RconConnector rconConnector,
            String nodeId,
            KnownServers known,
            KeyedLanes workers) {
        this(backend, docker, rconConnector, nodeId, known, workers, COMPLETE_RETRY_DELAY);
    }

    private CommandPoller(
            AgentBackendClient backend,
            ContainerRuntime docker,
            RconConnector rconConnector,
            String nodeId,
            KnownServers known,
            KeyedLanes workers,
            Duration completeRetryDelay) {
        GracefulStop gracefulStop = new GracefulStop(docker, rconConnector, DRAIN_WARNING);
        Predicate<Exception> absorbed = e -> false;
        CommandCompletion completion = new CommandCompletion(backend, recent, completeRetryDelay, absorbed);
        this.dispatcher = new CommandDispatcher(
                backend,
                nodeId,
                known,
                workers,
                recent,
                completion,
                absorbed,
                List.of(
                        new ConsoleTailHandler(docker),
                        new ExecuteHandler(rconConnector),
                        new StatsHandler(docker, new RconPlayerCounter(rconConnector)),
                        new RestartHandler(docker, gracefulStop)),
                List.of());
    }

    public void tick() {
        dispatcher.tick();
    }

    public void executePushed(PendingCommand command) {
        dispatcher.dispatch(command);
    }
}
