package marmot.api;

import io.javalin.Javalin;
import io.javalin.config.RoutesConfig;
import io.javalin.http.Context;
import io.javalin.http.HttpStatus;
import io.javalin.json.JavalinJackson;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.function.Supplier;
import marmot.local.LocalBackend;
import marmot.local.LocalProblem;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class ApiServer implements AutoCloseable {
    private static final Logger LOGGER = LoggerFactory.getLogger(ApiServer.class);

    static final String SPEC_RESOURCE = "/api/openapi.yaml";

    private final Javalin app;

    private ApiServer(Javalin app) {
        this.app = app;
    }

    public static ApiServer start(
            LocalBackend backend, Supplier<String> metrics, @Nullable String token, String host, int port) {
        ApiRoutes routes = new ApiRoutes(backend, metrics, OpenApiDocument.json(spec()));
        byte[] expected = token == null ? null : token.getBytes(StandardCharsets.UTF_8);
        Javalin app = Javalin.create(config -> {
            config.startup.showJavalinBanner = false;
            config.jsonMapper(new JavalinJackson(ApiJson.MAPPER, false));
            register(config.routes, routes.all(), expected);
            errors(config.routes);
        });
        app.start(host, port);
        LOGGER.info("api listening on {}:{}{}", host, app.port(), token == null ? " without a token" : "");
        return new ApiServer(app);
    }

    public int port() {
        return app.port();
    }

    @Override
    public void close() {
        app.stop();
    }

    static byte[] spec() {
        try (InputStream in = ApiServer.class.getResourceAsStream(SPEC_RESOURCE)) {
            if (in == null) {
                throw new IllegalStateException(SPEC_RESOURCE + " is missing from the build");
            }
            return in.readAllBytes();
        } catch (IOException e) {
            throw new IllegalStateException("could not read " + SPEC_RESOURCE, e);
        }
    }

    private static void register(RoutesConfig config, List<Route> routes, byte @Nullable [] token) {
        for (Route route : routes) {
            io.javalin.http.Handler handler = route.open() ? route.handler() : guarded(route.handler(), token);
            switch (route.method()) {
                case "get" -> config.get(route.path(), handler);
                case "post" -> config.post(route.path(), handler);
                case "patch" -> config.patch(route.path(), handler);
                case "delete" -> config.delete(route.path(), handler);
                default -> throw new IllegalArgumentException("unsupported method " + route.method());
            }
        }
    }

    private static io.javalin.http.Handler guarded(io.javalin.http.Handler handler, byte @Nullable [] token) {
        if (token == null) {
            return handler;
        }
        return ctx -> {
            if (!authorized(ctx, token)) {
                ctx.status(HttpStatus.UNAUTHORIZED)
                        .header("WWW-Authenticate", "Bearer")
                        .json(new Bodies.Problem("a valid bearer token is required"));
                return;
            }
            handler.handle(ctx);
        };
    }

    static boolean authorized(Context ctx, byte[] token) {
        String header = ctx.header("Authorization");
        if (header == null || !header.regionMatches(true, 0, "Bearer ", 0, 7)) {
            return false;
        }
        byte[] given = header.substring(7).strip().getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(given, token);
    }

    private static void errors(RoutesConfig config) {
        config.exception(LocalProblem.class, (e, ctx) -> ctx.status(status(e.kind()))
                .json(new Bodies.Problem(String.valueOf(e.getMessage()))));
        config.exception(Exception.class, (e, ctx) -> {
            LOGGER.error("{} {} failed", ctx.method(), ctx.path(), e);
            ctx.status(HttpStatus.INTERNAL_SERVER_ERROR).json(new Bodies.Problem("internal error, see the log"));
        });
        config.error(404, "*", ctx -> {
            String type = ctx.res().getContentType();
            if (type == null || !type.startsWith("application/json")) {
                ctx.json(new Bodies.Problem("not found"));
            }
        });
    }

    static HttpStatus status(LocalProblem.Kind kind) {
        return switch (kind) {
            case NOT_FOUND -> HttpStatus.NOT_FOUND;
            case CONFLICT -> HttpStatus.CONFLICT;
            case INVALID -> HttpStatus.BAD_REQUEST;
            case TIMEOUT -> HttpStatus.GATEWAY_TIMEOUT;
        };
    }
}
