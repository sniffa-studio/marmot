package marmot.application.command.handler;

import java.util.Set;
import marmot.application.command.dispatch.CommandResult;
import marmot.application.command.dispatch.ServerCommandHandler;
import marmot.application.port.runtime.RconClient;
import marmot.application.port.runtime.RconConnector;
import marmot.domain.command.PendingCommand;
import marmot.domain.server.DesiredServer;
import marmot.domain.server.Reach;

public final class ExecuteHandler implements ServerCommandHandler {
    private final RconConnector rcon;

    public ExecuteHandler(RconConnector rcon) {
        this.rcon = rcon;
    }

    @Override
    public Set<PendingCommand.Type> types() {
        return Set.of(PendingCommand.Type.EXECUTE);
    }

    @Override
    public boolean runsOnServerLane() {
        return true;
    }

    @Override
    public CommandResult handle(PendingCommand command, DesiredServer server) throws Exception {
        if (!server.hasRcon()) {
            return CommandResult.failed("RCON is not configured for this server");
        }
        try (RconClient client = rcon.connect(Reach.host(server), Reach.rconPort(server), server.rconPassword())) {
            return CommandResult.ok(client.sendCommand(command.commandText()));
        }
    }
}
