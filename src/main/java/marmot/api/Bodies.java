package marmot.api;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import marmot.config.ServerDefinition;
import marmot.domain.server.DesiredServer;
import marmot.domain.server.Reach;
import marmot.domain.status.ReportedStats;
import marmot.domain.status.RunState;
import marmot.host.HostCapacity;
import marmot.local.ServerStore;
import marmot.local.ServerView;
import org.jspecify.annotations.Nullable;

final class Bodies {
    private Bodies() {}

    record Problem(String error) {}

    record CreateServer(
            @Nullable String name,
            @Nullable String image,
            @Nullable String type,
            @Nullable String version,
            @Nullable Integer port,
            @Nullable Integer memoryMb,
            @Nullable Map<String, String> env,
            @Nullable String state,
            @Nullable Boolean rcon,
            @Nullable Integer rconPort,
            @Nullable Boolean exposed,
            @Nullable String template,
            @Nullable List<String> layers,
            @Nullable String sleepAfter) {
        ServerDefinition definition() {
            return new ServerDefinition(image, type, version, port, memoryMb, env, state, rcon, rconPort, exposed,
                    template, layers, sleepAfter);
        }
    }

    record UpdateServer(
            @Nullable String state,
            @Nullable Integer memoryMb,
            @Nullable Map<String, String> env,
            @Nullable String sleepAfter) {
        ServerStore.Change change() {
            return new ServerStore.Change(state, memoryMb, env, sleepAfter);
        }
    }

    record Command(@Nullable String command) {}

    record CommandResult(boolean success, String output) {}

    record Console(List<String> lines) {}

    record Wake(@Nullable String server, @Nullable String player, @Nullable String uuid) {}

    record Woken(String server, boolean starting) {}

    record Players(int online, int max) {}

    record Server(
            String name,
            String origin,
            String image,
            String type,
            String version,
            int port,
            int rconPort,
            int memoryMb,
            Map<String, String> env,
            String desiredState,
            String status,
            @Nullable String message,
            @Nullable String template,
            boolean proxy,
            boolean exposed,
            @Nullable Double cpuPercent,
            @Nullable Long memoryUsedMb,
            @Nullable Players players,
            long sleepAfterSeconds,
            @Nullable Instant reportedAt) {

        static Server of(ServerView view) {
            DesiredServer desired = view.desired();
            ReportedStats stats = view.stats();
            return new Server(
                    view.name(),
                    view.origin().name().toLowerCase(java.util.Locale.ROOT),
                    desired.image(),
                    desired.serverType(),
                    desired.version(),
                    desired.port(),
                    desired.rconPort(),
                    desired.memoryMb(),
                    desired.extraEnv(),
                    view.definition().asleep()
                            ? ServerDefinition.ASLEEP
                            : desired.desiredState().name().toLowerCase(java.util.Locale.ROOT),
                    view.state() == null ? "unknown" : view.state().name().toLowerCase(java.util.Locale.ROOT),
                    view.message(),
                    desired.template().isBlank() ? null : desired.template(),
                    desired.proxy(),
                    desired.exposed(),
                    stats == null ? null : stats.cpuPercent(),
                    stats == null ? null : stats.memoryUsedMb(),
                    stats == null ? null : new Players(stats.playersOnline(), stats.playersMax()),
                    view.sleepAfter().toSeconds(),
                    view.reportedAt());
        }
    }

    record ServerList(List<Server> servers) {}

    record Discovered(
            String name,
            @Nullable String group,
            String state,
            boolean ready,
            boolean proxy,
            int players,
            int maxPlayers,
            String address,
            String hostAddress) {

        static Discovered of(ServerView view) {
            DesiredServer desired = view.desired();
            ReportedStats stats = view.stats();
            int containerPort = desired.proxy() ? Reach.PROXY_PORT : Reach.GAME_PORT;
            return new Discovered(
                    view.name(),
                    desired.template().isBlank() ? null : desired.template(),
                    discoveryState(view),
                    discoveryState(view).equals(RUNNING),
                    desired.proxy(),
                    stats == null ? 0 : stats.playersOnline(),
                    stats == null ? 0 : stats.playersMax(),
                    desired.containerName() + ":" + containerPort,
                    "127.0.0.1:" + desired.port());
        }
    }

    static final String RUNNING = "running";

    static String discoveryState(ServerView view) {
        if (view.definition().asleep()) {
            return ServerDefinition.ASLEEP;
        }
        if (view.desired().desiredState() == DesiredServer.DesiredState.STOPPED) {
            return ServerDefinition.STOPPED;
        }
        RunState state = view.state();
        if (state == RunState.RUNNING) {
            return RUNNING;
        }
        if (state == RunState.FAILED) {
            return "failed";
        }
        return "starting";
    }

    record Discovery(String node, List<Discovered> servers) {}

    record Node(
            String node,
            String network,
            int servers,
            @Nullable List<String> templates,
            HostCapacity.@Nullable Snapshot capacity) {}
}
