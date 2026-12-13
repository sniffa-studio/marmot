package marmot.command;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import marmot.backend.ReconnectingStream;
import marmot.application.port.backend.CommandSource;
import marmot.domain.command.PendingCommand;

public final class CommandStream {
    private static final Logger LOGGER = LoggerFactory.getLogger(CommandStream.class);

    private final CommandSource backend;
    private final CommandPoller poller;
    private final String nodeId;
    private final ReconnectingStream stream;
    private final ExecutorService worker = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "marmot-pushed-commands");
        thread.setDaemon(true);
        return thread;
    });

    public CommandStream(CommandSource backend, CommandPoller poller, String nodeId) {
        this.backend = backend;
        this.poller = poller;
        this.nodeId = nodeId;
        this.stream = new ReconnectingStream("command stream", this::open, () -> worker.execute(poller::tick));
    }

    public void start() {
        stream.start();
    }

    private void open() {
        backend.watchCommands(nodeId, new CommandSource.CommandListener() {
            @Override
            public void onCommand(PendingCommand command) {
                stream.delivered();
                LOGGER.info("command {} pushed for server {}", command.id(), command.serverId());
                worker.execute(() -> run(command));
            }

            @Override
            public void onClosed(Throwable error) {
                stream.closed(error);
            }
        });
    }

    private void run(PendingCommand command) {
        try {
            poller.executePushed(command);
        } catch (RuntimeException e) {
            LOGGER.error("pushed command {} failed", command.id(), e);
        }
    }
}
