package marmot.application.port.backend;

import java.io.IOException;
import java.util.List;
import java.util.Set;
import org.jspecify.annotations.Nullable;

public interface ConsolePublisher {
    void watchConsoleInterest(String nodeId, ConsoleInterestListener listener);

    void pushConsole(String nodeId, String serverId, List<String> lines) throws IOException;

    interface ConsoleInterestListener {
        void onInterest(Set<String> serverIds);

        void onClosed(@Nullable Throwable error);
    }
}
