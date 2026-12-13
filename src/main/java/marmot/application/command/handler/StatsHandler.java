package marmot.application.command.handler;

import java.util.Set;
import marmot.application.command.dispatch.CommandResult;
import marmot.application.command.dispatch.ServerCommandHandler;
import marmot.application.port.runtime.ContainerRuntime;
import marmot.application.port.runtime.PlayerCounter;
import marmot.domain.command.PendingCommand;
import marmot.domain.container.ContainerStats;
import marmot.domain.server.DesiredServer;
import marmot.domain.status.Players;
import marmot.domain.status.ReportedStats;

public final class StatsHandler implements ServerCommandHandler {
    private final ContainerRuntime runtime;
    private final PlayerCounter players;

    public StatsHandler(ContainerRuntime runtime, PlayerCounter players) {
        this.runtime = runtime;
        this.players = players;
    }

    @Override
    public Set<PendingCommand.Type> types() {
        return Set.of(PendingCommand.Type.STATS);
    }

    @Override
    public CommandResult handle(PendingCommand command, DesiredServer server) throws Exception {
        ContainerStats container = runtime.stats(server.containerName());
        Players count = players.count(server);
        return CommandResult.ok(new ReportedStats(
                container.cpuPercent(),
                container.memoryUsedMb(),
                container.memoryLimitMb(),
                count.online(),
                count.max()));
    }
}
