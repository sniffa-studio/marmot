package marmot.application.command.dispatch;

import java.util.Set;
import marmot.domain.command.PendingCommand;
import marmot.domain.server.DesiredServer;

public interface ServerCommandHandler {
    Set<PendingCommand.Type> types();

    default boolean needsFreshState() {
        return false;
    }

    default boolean runsOnServerLane() {
        return false;
    }

    CommandResult handle(PendingCommand command, DesiredServer server) throws Exception;
}
