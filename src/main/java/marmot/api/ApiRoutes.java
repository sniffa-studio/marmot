package marmot.api;

import io.javalin.http.Context;
import io.javalin.http.HttpStatus;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;
import marmot.application.port.backend.Heartbeat;
import marmot.domain.command.PendingCommand;
import marmot.local.LocalBackend;
import marmot.local.LocalProblem;
import marmot.local.ServerView;
import org.jspecify.annotations.Nullable;

final class ApiRoutes {
    static final int DEFAULT_CONSOLE_LINES = 200;

    static final int MOST_CONSOLE_LINES = 2000;

    static final long COMMAND_SECONDS = 30;

    static final long RESTART_SECONDS = 150;

    private final LocalBackend backend;
    private final Supplier<String> metrics;
    private final byte[] openApi;

    ApiRoutes(LocalBackend backend, Supplier<String> metrics, byte[] openApi) {
        this.backend = backend;
        this.metrics = metrics;
        this.openApi = openApi.clone();
    }

    List<Route> all() {
        return List.of(
                new Route("get", "/healthz", true, ctx -> ctx.result("ok")),
                new Route("get", "/v1/openapi.json", true, this::openApi),
                new Route("get", "/metrics", false, ctx -> ctx.contentType("text/plain; version=0.0.4")
                        .result(metrics.get())),
                new Route("get", "/v1/node", false, this::node),
                new Route("get", "/v1/servers", false, this::list),
                new Route("post", "/v1/servers", false, this::create),
                new Route("get", "/v1/servers/{name}", false, this::show),
                new Route("patch", "/v1/servers/{name}", false, this::update),
                new Route("delete", "/v1/servers/{name}", false, this::delete),
                new Route("post", "/v1/servers/{name}/restart", false, this::restart),
                new Route("post", "/v1/servers/{name}/command", false, this::command),
                new Route("get", "/v1/servers/{name}/console", false, this::console),
                new Route("post", "/v1/wake", false, this::wake),
                new Route("get", "/v1/discovery", false, this::discovery));
    }

    private void openApi(Context ctx) {
        ctx.contentType("application/json").result(openApi);
    }

    private void node(Context ctx) {
        Heartbeat heartbeat = backend.heartbeat();
        ctx.json(new Bodies.Node(
                backend.config().node(),
                backend.config().network(),
                backend.servers().size(),
                heartbeat == null ? null : heartbeat.templates(),
                heartbeat == null ? null : heartbeat.capacity()));
    }

    private void list(Context ctx) {
        List<Bodies.Server> servers = new ArrayList<>();
        for (ServerView view : backend.servers()) {
            servers.add(Bodies.Server.of(view));
        }
        ctx.json(new Bodies.ServerList(servers));
    }

    private void show(Context ctx) {
        String name = ctx.pathParam("name");
        ServerView view = backend.server(name).orElseThrow(() -> notFound(name));
        ctx.json(Bodies.Server.of(view));
    }

    private void create(Context ctx) throws IOException {
        Bodies.CreateServer body = body(ctx, Bodies.CreateServer.class);
        if (body.name() == null || body.name().isBlank()) {
            throw invalid("name is required");
        }
        ServerView view = backend.create(body.name(), body.definition());
        ctx.status(HttpStatus.CREATED).json(Bodies.Server.of(view));
    }

    private void update(Context ctx) throws IOException {
        Bodies.UpdateServer body = body(ctx, Bodies.UpdateServer.class);
        ctx.json(Bodies.Server.of(backend.update(ctx.pathParam("name"), body.change())));
    }

    private void delete(Context ctx) throws IOException {
        backend.delete(ctx.pathParam("name"));
        ctx.status(HttpStatus.NO_CONTENT);
    }

    private void restart(Context ctx) throws Exception {
        LocalBackend.CommandOutcome outcome =
                run(ctx.pathParam("name"), PendingCommand.Type.RESTART, "", Map.of(), RESTART_SECONDS);
        ctx.status(outcome.success() ? HttpStatus.OK : HttpStatus.CONFLICT)
                .json(new Bodies.CommandResult(outcome.success(), outcome.result()));
    }

    private void command(Context ctx) throws Exception {
        Bodies.Command body = body(ctx, Bodies.Command.class);
        if (body.command() == null || body.command().isBlank()) {
            throw invalid("command is required");
        }
        LocalBackend.CommandOutcome outcome = run(
                ctx.pathParam("name"), PendingCommand.Type.EXECUTE, body.command().strip(), Map.of(), COMMAND_SECONDS);
        ctx.status(outcome.success() ? HttpStatus.OK : HttpStatus.CONFLICT)
                .json(new Bodies.CommandResult(outcome.success(), outcome.result()));
    }

    private void console(Context ctx) throws Exception {
        int lines = consoleLines(ctx.queryParam("lines"));
        LocalBackend.CommandOutcome outcome = run(
                ctx.pathParam("name"),
                PendingCommand.Type.CONSOLE_TAIL,
                "",
                Map.of("lines", String.valueOf(lines)),
                COMMAND_SECONDS);
        if (!outcome.success()) {
            ctx.status(HttpStatus.CONFLICT).json(new Bodies.Problem(outcome.result()));
            return;
        }
        List<String> split = outcome.result().isEmpty()
                ? List.of()
                : Arrays.asList(outcome.result().split("\r?\n"));
        ctx.json(new Bodies.Console(split));
    }

    private void wake(Context ctx) throws IOException {
        Bodies.Wake body = body(ctx, Bodies.Wake.class);
        if (body.server() == null || body.server().isBlank()) {
            throw invalid("server is required");
        }
        boolean starting = backend.wake(body.server());
        ctx.status(starting ? HttpStatus.ACCEPTED : HttpStatus.OK).json(new Bodies.Woken(body.server(), starting));
    }

    private void discovery(Context ctx) {
        List<Bodies.Discovered> servers = new ArrayList<>();
        for (ServerView view : backend.servers()) {
            servers.add(Bodies.Discovered.of(view));
        }
        ctx.json(new Bodies.Discovery(backend.config().node(), servers));
    }

    static int consoleLines(@Nullable String raw) {
        if (raw == null || raw.isBlank()) {
            return DEFAULT_CONSOLE_LINES;
        }
        try {
            int lines = Integer.parseInt(raw.strip());
            if (lines < 1 || lines > MOST_CONSOLE_LINES) {
                throw invalid("lines must be between 1 and " + MOST_CONSOLE_LINES);
            }
            return lines;
        } catch (NumberFormatException e) {
            throw invalid("lines must be a number");
        }
    }

    private LocalBackend.CommandOutcome run(
            String name, PendingCommand.Type type, String text, Map<String, String> args, long seconds)
            throws InterruptedException {
        try {
            return backend.submit(name, type, text, args).get(seconds, TimeUnit.SECONDS);
        } catch (TimeoutException e) {
            throw new LocalProblem(LocalProblem.Kind.TIMEOUT, "no answer from " + name + " within " + seconds + "s");
        } catch (ExecutionException e) {
            throw new IllegalStateException("command failed", e.getCause());
        }
    }

    private static <T> T body(Context ctx, Class<T> type) {
        try {
            T value = ApiJson.MAPPER.readValue(ctx.bodyAsBytes(), type);
            if (value == null) {
                throw invalid("a JSON body is required");
            }
            return value;
        } catch (IOException e) {
            throw invalid("the body is not valid JSON for this request: " + firstLine(e.getMessage()));
        }
    }

    private static String firstLine(@Nullable String message) {
        if (message == null) {
            return "unreadable";
        }
        int newline = message.indexOf('\n');
        return newline < 0 ? message : message.substring(0, newline);
    }

    private static LocalProblem notFound(String name) {
        return new LocalProblem(LocalProblem.Kind.NOT_FOUND, "no server named " + name);
    }

    private static LocalProblem invalid(String message) {
        return new LocalProblem(LocalProblem.Kind.INVALID, message);
    }
}
