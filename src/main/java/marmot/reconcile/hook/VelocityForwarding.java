package marmot.reconcile.hook;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import marmot.adapter.docker.run.ContainerUser;
import marmot.domain.container.ContainerSpec;
import marmot.domain.server.DesiredServer;
import marmot.files.directory.ServerDirectories;
import marmot.files.path.ContainedPaths;

final class VelocityForwarding {
    private static final Logger LOGGER = LoggerFactory.getLogger(VelocityForwarding.class);

    static final String CONFIG_PATH = "config/paper-global.yml";

    static final String SECRET_FILE = "forwarding.secret";

    private static final Duration CHOWN_TIMEOUT = Duration.ofSeconds(10);

    private static final int MAX_SECRET_BYTES = 1024;

    private static final int MAX_CONFIG_BYTES = 1024 * 1024;

    private VelocityForwarding() {}

    static void ensureReachableThroughProxy(
            DesiredServer server, List<DesiredServer> knownServers, ServerDirectories directories) {
        if (server.proxy()
                || server.exposed()
                || ContainerSpec.MINESTOM.equals(server.serverType())
                || knownServers.stream().noneMatch(DesiredServer::proxy)) {
            return;
        }
        try {
            String secret = forwardingSecret(knownServers, directories);
            if (secret == null) {
                LOGGER.warn(
                        "the proxy on this node has not written its forwarding secret yet, so {} "
                                + "refuses players the proxy sends it until it has",
                        server.containerName());
                return;
            }
            ensure(directories.dataPath(server.containerName(), server.template()), secret);
        } catch (Exception e) {
            LOGGER.warn("could not set up velocity forwarding for {}", server.containerName(), e);
        }
    }

    static String forwardingSecret(List<DesiredServer> knownServers, ServerDirectories directories) throws IOException {
        for (DesiredServer server : knownServers) {
            if (!server.proxy()) {
                continue;
            }
            Path proxyDir = directories.dataPath(server.containerName(), server.template());
            Path secret = proxyDir.resolve(SECRET_FILE);
            if (ContainedPaths.isRegularFile(proxyDir, secret)) {
                return ContainedPaths.readString(proxyDir, secret, MAX_SECRET_BYTES)
                        .strip();
            }
        }
        return null;
    }

    static boolean ensure(Path dataDir, String secret) throws IOException {
        if (secret == null || secret.isBlank()) {
            return false;
        }
        Path config = ContainedPaths.checked(dataDir, dataDir.resolve(CONFIG_PATH));

        if (!Files.exists(config, LinkOption.NOFOLLOW_LINKS)) {
            ContainedPaths.createDirectories(dataDir, config.getParent());
            ContainedPaths.writeString(dataDir, config, """
                proxies:
                  velocity:
                    enabled: true
                    online-mode: true
                    secret: %s
                """.formatted(quote(secret)));
            giveToTheServer(config.getParent());
            giveToTheServer(config);
            return true;
        }

        String existing = ContainedPaths.readString(dataDir, config, MAX_CONFIG_BYTES);
        String patched = patch(existing, secret);
        if (patched == null) {
            LOGGER.warn(
                    "{} has no velocity block - leaving it alone. A server whose config was not "
                            + "written by Paper has to enable forwarding itself, or the proxy will refuse it",
                    config);
            return false;
        }
        if (patched.equals(existing)) {
            return true;
        }
        ContainedPaths.writeString(dataDir, config, patched);
        giveToTheServer(config);
        LOGGER.info("enabled velocity forwarding in {}", config);
        return true;
    }

    private static void giveToTheServer(Path path) {
        try {
            if (!ContainerUser.chown(path, CHOWN_TIMEOUT)) {
                LOGGER.warn(
                        "could not give {} to {} - the server may not be able to write it",
                        path,
                        ContainerUser.UID_GID);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    static String patch(String yaml, String secret) {
        List<String> lines = new ArrayList<>(List.of(yaml.split("\n", -1)));

        int start = -1;
        int blockIndent = -1;
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            if (line.strip().equals("velocity:")) {
                start = i;
                blockIndent = indentOf(line);
                break;
            }
        }
        if (start < 0) {
            return null;
        }

        boolean sawEnabled = false;
        boolean sawSecret = false;
        for (int i = start + 1; i < lines.size(); i++) {
            String line = lines.get(i);
            if (line.isBlank()) {
                continue;
            }
            if (indentOf(line) <= blockIndent) {
                break;
            }

            String indent = " ".repeat(indentOf(line));
            String key = line.strip().split(":", 2)[0];
            if (key.equals("enabled")) {
                lines.set(i, indent + "enabled: true");
                sawEnabled = true;
            } else if (key.equals("secret")) {
                lines.set(i, indent + "secret: " + quote(secret));
                sawSecret = true;
            }
        }

        if (!sawEnabled || !sawSecret) {
            String indent = " ".repeat(blockIndent + 2);
            int insertAt = start + 1;
            if (!sawEnabled) {
                lines.add(insertAt++, indent + "enabled: true");
            }
            if (!sawSecret) {
                lines.add(insertAt, indent + "secret: " + quote(secret));
            }
        }
        return String.join("\n", lines);
    }

    private static int indentOf(String line) {
        int i = 0;
        while (i < line.length() && line.charAt(i) == ' ') {
            i++;
        }
        return i;
    }

    private static String quote(String secret) {
        return "'" + secret.replace("'", "''") + "'";
    }
}
