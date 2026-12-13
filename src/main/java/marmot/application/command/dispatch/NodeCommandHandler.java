package marmot.application.command.dispatch;

import java.util.Set;
import marmot.domain.command.PendingCommand;

public interface NodeCommandHandler {
    Set<PendingCommand.Type> types();

    CommandResult handle(PendingCommand command) throws Exception;
}
