package marmot.application.command.handler;

import java.util.Set;
import marmot.application.command.dispatch.CommandResult;
import marmot.application.command.dispatch.ServerCommandHandler;
import marmot.application.port.runtime.ContainerRuntime;
import marmot.domain.command.PendingCommand;
import marmot.domain.server.DesiredServer;

public final class ConsoleTailHandler implements ServerCommandHandler {
    private static final int LINES = 200;

    private static final int MOST_LINES = 2000;

    private final ContainerRuntime runtime;

    public ConsoleTailHandler(ContainerRuntime runtime) {
        this.runtime = runtime;
    }

    static int lines(PendingCommand command) {
        String raw = command.args().get("lines");
        if (raw == null) {
            return LINES;
        }
        try {
            return Math.clamp(Integer.parseInt(raw.strip()), 1, MOST_LINES);
        } catch (NumberFormatException e) {
            return LINES;
        }
    }

    @Override
    public Set<PendingCommand.Type> types() {
        return Set.of(PendingCommand.Type.CONSOLE_TAIL);
    }

    @Override
    public CommandResult handle(PendingCommand command, DesiredServer server) throws Exception {
        return CommandResult.ok(runtime.logs(server.containerName(), lines(command)));
    }
}
