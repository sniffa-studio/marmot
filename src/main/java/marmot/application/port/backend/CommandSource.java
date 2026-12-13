package marmot.application.port.backend;

import java.io.IOException;
import java.util.List;
import org.jspecify.annotations.Nullable;
import marmot.domain.command.PendingCommand;
import marmot.domain.status.ReportedStats;

public interface CommandSource {
    List<PendingCommand> listPendingCommands(String nodeId) throws IOException;

    void watchCommands(String nodeId, CommandListener listener);

    void completeCommand(String commandId, boolean success, String result, @Nullable ReportedStats stats)
            throws IOException;

    interface CommandListener {
        void onCommand(PendingCommand command);

        void onClosed(@Nullable Throwable error);
    }
}
