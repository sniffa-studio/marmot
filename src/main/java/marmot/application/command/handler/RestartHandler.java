package marmot.application.command.handler;

import java.util.Set;
import marmot.application.command.dispatch.CommandResult;
import marmot.application.command.dispatch.ServerCommandHandler;
import marmot.application.port.runtime.ContainerRuntime;
import marmot.domain.command.PendingCommand;
import marmot.domain.server.DesiredServer;
import marmot.drain.GracefulStop;

public final class RestartHandler implements ServerCommandHandler {
    private final ContainerRuntime runtime;
    private final GracefulStop gracefulStop;

    public RestartHandler(ContainerRuntime runtime, GracefulStop gracefulStop) {
        this.runtime = runtime;
        this.gracefulStop = gracefulStop;
    }

    @Override
    public Set<PendingCommand.Type> types() {
        return Set.of(PendingCommand.Type.RESTART);
    }

    @Override
    public boolean needsFreshState() {
        return true;
    }

    @Override
    public boolean runsOnServerLane() {
        return true;
    }

    @Override
    public CommandResult handle(PendingCommand command, DesiredServer server) throws Exception {
        if (server.desiredState() != DesiredServer.DesiredState.RUNNING) {
            return CommandResult.failed("the server is meant to be stopped, start it instead");
        }
        if (!runtime.exists(server.containerName())) {
            return CommandResult.ok("no container yet, the reconciler is about to start it");
        }
        gracefulStop.stop(server, GracefulStop.Reason.RESTART);
        return CommandResult.ok(
                "stopped, the server comes back within a few seconds");
    }
}
