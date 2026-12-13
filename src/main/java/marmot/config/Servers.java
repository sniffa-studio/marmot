package marmot.config;

import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import marmot.domain.server.DesiredServer;
import org.jspecify.annotations.Nullable;

public final class Servers {
    public static final String SERVER_IMAGE = "itzg/minecraft-server";

    public static final String PROXY_IMAGE = "itzg/mc-proxy";

    public static final Set<String> PROXY_TYPES = Set.of("VELOCITY", "BUNGEECORD", "WATERFALL");

    static final int RCON_OFFSET = 10000;

    private Servers() {}

    public static DesiredServer toDesired(
            String name, ServerDefinition server, Map<String, TemplateDefinition> templates, byte[] secret) {
        TemplateDefinition template = server.template() == null ? null : templates.get(server.template());
        String type = upper(first(server.type(), template == null ? null : template.type(), "PAPER"));
        boolean proxy = PROXY_TYPES.contains(type);
        String image = first(
                server.image(), template == null ? null : template.image(), proxy ? PROXY_IMAGE : SERVER_IMAGE);
        String version = first(server.version(), template == null ? null : template.version(), "LATEST");
        Integer memory = server.memoryMb() != null
                ? server.memoryMb()
                : template == null ? null : template.memoryMb();
        Map<String, String> env = new LinkedHashMap<>();
        if (template != null && template.env() != null) {
            env.putAll(template.env());
        }
        if (server.env() != null) {
            env.putAll(server.env());
        }
        int rconPort = rconPort(server, template);
        List<String> layers = server.layers() != null
                ? server.layers()
                : template == null || template.layers() == null ? List.of() : template.layers();
        return new DesiredServer(
                name,
                "",
                image,
                server.stopped() ? DesiredServer.DesiredState.STOPPED : DesiredServer.DesiredState.RUNNING,
                server.port() == null ? 0 : server.port(),
                name,
                rconPort,
                rconPort > 0 ? rconPassword(secret, name) : "",
                type,
                version,
                proxy,
                memory == null ? 0 : memory,
                env,
                server.template() == null ? "" : server.template(),
                layers,
                false,
                false,
                template == null || template.artifacts() == null ? List.of() : template.artifacts(),
                template == null || template.maps() == null ? List.of() : template.maps(),
                template == null || template.mapMode() == null ? "" : template.mapMode(),
                Boolean.TRUE.equals(server.exposed()));
    }

    public static int rconPort(ServerDefinition server) {
        return rconPort(server, null);
    }

    static int rconPort(ServerDefinition server, @Nullable TemplateDefinition template) {
        boolean enabled = server.rcon() != null
                ? server.rcon()
                : template == null || template.rcon() == null || template.rcon();
        if (!enabled) {
            return 0;
        }
        if (server.rconPort() != null) {
            return server.rconPort();
        }
        int port = server.port() == null ? 0 : server.port();
        if (port == 0) {
            return 0;
        }
        return port + RCON_OFFSET <= 65535 ? port + RCON_OFFSET : port - RCON_OFFSET;
    }

    public static String rconPassword(byte[] secret, String name) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret, "HmacSHA256"));
            byte[] digest = mac.doFinal(("rcon:" + name).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest, 0, 16);
        } catch (NoSuchAlgorithmException | InvalidKeyException e) {
            throw new IllegalStateException("HmacSHA256 is required by every Java platform", e);
        }
    }

    private static String upper(String value) {
        return value.toUpperCase(Locale.ROOT);
    }

    private static String first(@Nullable String a, @Nullable String b, String fallback) {
        if (a != null && !a.isBlank()) {
            return a.strip();
        }
        if (b != null && !b.isBlank()) {
            return b.strip();
        }
        return fallback;
    }
}
