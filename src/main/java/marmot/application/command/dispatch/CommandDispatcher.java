package marmot.application.command.dispatch;

import java.io.IOException;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import marmot.application.port.backend.CommandSource;
import marmot.backend.KnownServers;
import marmot.concurrency.KeyedLanes;
import marmot.domain.command.PendingCommand;
import marmot.domain.server.DesiredServer;

public final class CommandDispatcher {
    private static final Logger LOGGER = LoggerFactory.getLogger(CommandDispatcher.class);

    private final CommandSource source;
    private final String nodeId;
    private final KnownServers known;
    private final KeyedLanes lanes;
    private final RecentCommands recent;
    private final CommandCompletion completion;
    private final Predicate<Exception> absorbed;
    private final Map<PendingCommand.Type, ServerCommandHandler> serverHandlers =
            new EnumMap<>(PendingCommand.Type.class);
    private final Map<PendingCommand.Type, NodeCommandHandler> nodeHandlers = new EnumMap<>(PendingCommand.Type.class);

    public CommandDispatcher(
            CommandSource source,
            String nodeId,
            KnownServers known,
            KeyedLanes lanes,
            RecentCommands recent,
            CommandCompletion completion,
            Predicate<Exception> absorbed,
            List<ServerCommandHandler> serverHandlers,
            List<NodeCommandHandler> nodeHandlers) {
        this.source = source;
        this.nodeId = nodeId;
        this.known = known;
        this.lanes = lanes;
        this.recent = recent;
        this.completion = completion;
        this.absorbed = absorbed;
        for (ServerCommandHandler handler : serverHandlers) {
            handler.types().forEach(type -> register(this.serverHandlers, type, handler));
        }
        for (NodeCommandHandler handler : nodeHandlers) {
            handler.types().forEach(type -> register(this.nodeHandlers, type, handler));
        }
    }

    private <H> void register(Map<PendingCommand.Type, H> handlers, PendingCommand.Type type, H handler) {
        if (serverHandlers.containsKey(type) || nodeHandlers.containsKey(type) || handlers.put(type, handler) != null) {
            throw new IllegalArgumentException("two handlers for " + type);
        }
    }

    public boolean handles(PendingCommand.Type type) {
        return serverHandlers.containsKey(type) || nodeHandlers.containsKey(type);
    }

    public void tick() {
        List<PendingCommand> pending;
        try {
            pending = source.listPendingCommands(nodeId);
        } catch (IOException e) {
            if (!absorbed.test(e)) {
                LOGGER.warn("listPendingCommands failed, skipping this tick", e);
            }
            return;
        }
        for (PendingCommand command : pending) {
            dispatch(command);
        }
    }

    public void dispatch(PendingCommand command) {
        NodeCommandHandler nodeHandler = nodeHandlers.get(command.type());
        if (nodeHandler != null) {
            once(command, () -> runOnNode(nodeHandler, command));
            return;
        }
        ServerCommandHandler handler = serverHandlers.get(command.type());
        if (handler == null) {
            once(command, () -> completion.complete(command.id(), CommandResult.failed("unsupported command")));
            return;
        }
        Optional<DesiredServer> server;
        try {
            server = handler.needsFreshState() ? known.fresh(command.serverId()) : known.byId(command.serverId());
        } catch (IOException e) {
            if (!absorbed.test(e)) {
                LOGGER.warn("discoverServers failed, failing command {}", command.id(), e);
            }
            completion.complete(command.id(), CommandResult.failed("the list of servers could not be read"));
            return;
        }
        if (server.isEmpty()) {
            once(command, () -> completion.complete(command.id(), CommandResult.failed("unknown server")));
            return;
        }
        DesiredServer target = server.get();
        Runnable work = () -> once(command, () -> runOnServer(handler, command, target));
        if (!handler.runsOnServerLane()) {
            work.run();
            return;
        }
        if (!lanes.submit(target.containerName(), work)) {
            LOGGER.info("command {} waits, server {} is busy", command.id(), target.containerName());
        }
    }

    private void once(PendingCommand command, Runnable work) {
        if (!recent.begin(command.id())) {
            LOGGER.info("command {} was already handled, skipping the repeat", command.id());
            return;
        }
        try {
            @Nullable CommandResult unreported = recent.unreported(command.id());
            if (unreported != null) {
                completion.complete(command.id(), unreported);
                return;
            }
            work.run();
        } finally {
            recent.end(command.id());
        }
    }

    private void runOnServer(ServerCommandHandler handler, PendingCommand command, DesiredServer server) {
        CommandResult result;
        try {
            result = handler.handle(command, server);
        } catch (Exception e) {
            LOGGER.warn("command {} failed for server {}", command.type(), server.id(), e);
            result = CommandResult.failed(e);
        }
        completion.complete(command.id(), result);
    }

    private void runOnNode(NodeCommandHandler handler, PendingCommand command) {
        CommandResult result;
        try {
            result = handler.handle(command);
        } catch (Exception e) {
            LOGGER.warn("command {} {} failed", command.type(), command.id(), e);
            result = CommandResult.failed(e);
        }
        completion.complete(command.id(), result);
    }
}
