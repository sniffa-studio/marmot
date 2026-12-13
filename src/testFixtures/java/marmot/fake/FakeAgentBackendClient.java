package marmot.fake;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import marmot.application.port.backend.Heartbeat;
import marmot.backend.AgentBackendClient;
import marmot.domain.command.PendingCommand;
import marmot.domain.server.DesiredServer;
import marmot.domain.status.ReportedStats;
import marmot.domain.status.RunState;

public final class FakeAgentBackendClient implements AgentBackendClient {
    public record CompletedCommand(boolean success, String result, ReportedStats stats) {}

    public record PushedConsole(String serverId, List<String> lines) {}

    public List<DesiredServer> desiredServers = new ArrayList<>();
    public List<PendingCommand> pendingCommands = new ArrayList<>();
    public final Map<String, RunState> reportedStates = new LinkedHashMap<>();
    public final Map<String, String> reportedMessages = new LinkedHashMap<>();
    public final Map<String, CompletedCommand> completed = new LinkedHashMap<>();
    public final List<PushedConsole> pushed = new ArrayList<>();
    public final List<List<ServerStatsSample>> pushedStats = new ArrayList<>();
    public int discoverCalls;
    public int reportCalls;
    public int heartbeats;
    public int completeFailures;
    public boolean failDiscover;
    public boolean failListPending;

    @Override
    public List<DesiredServer> discoverServers(String nodeId) throws IOException {
        discoverCalls++;
        if (failDiscover) {
            throw new IOException("simulated discoverServers failure");
        }
        return desiredServers;
    }

    @Override
    public void reportStatus(String serverId, RunState state, String message, ReportedStats stats) {
        reportCalls++;
        reportedStates.put(serverId, state);
        reportedMessages.put(serverId, message);
    }

    @Override
    public void heartbeat(Heartbeat heartbeat) {
        heartbeats++;
    }

    @Override
    public List<PendingCommand> listPendingCommands(String nodeId) throws IOException {
        if (failListPending) {
            throw new IOException("simulated listPendingCommands failure");
        }
        return pendingCommands;
    }

    @Override
    public void completeCommand(String commandId, boolean success, String result, ReportedStats stats)
            throws IOException {
        if (completeFailures > 0) {
            completeFailures--;
            throw new IOException("simulated completeCommand failure");
        }
        completed.put(commandId, new CompletedCommand(success, result, stats));
    }

    @Override
    public void pushConsole(String nodeId, String serverId, List<String> lines) {
        pushed.add(new PushedConsole(serverId, List.copyOf(lines)));
    }

    @Override
    public void pushStats(String nodeId, List<ServerStatsSample> samples) {
        pushedStats.add(List.copyOf(samples));
    }

    @Override
    public void watchCommands(String nodeId, CommandListener listener) {}

    @Override
    public void watchServerChanges(String nodeId, ServerChangeListener listener) {}

    @Override
    public void watchStatsInterest(String nodeId, StatsInterestListener listener) {}

    @Override
    public void watchConsoleInterest(String nodeId, ConsoleInterestListener listener) {}
}
