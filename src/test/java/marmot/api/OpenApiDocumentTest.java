package marmot.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import marmot.config.MarmotConfig;
import marmot.local.ConfigSource;
import marmot.local.LocalBackend;
import marmot.local.ServerStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class OpenApiDocumentTest {

    @Test
    void theServedDocumentIsTheCommittedFile() throws Exception {
        assertThat(ApiServer.spec()).isEqualTo(Files.readAllBytes(Path.of("api/openapi.yaml")));
    }

    @Test
    void everyRouteIsDocumentedAndEveryDocumentedRouteExists(@TempDir Path dir) throws Exception {
        JsonNode paths = OpenApiDocument.parse(ApiServer.spec()).path("paths");
        Set<String> documented = new HashSet<>();
        for (Iterator<Map.Entry<String, JsonNode>> it = paths.fields(); it.hasNext(); ) {
            Map.Entry<String, JsonNode> path = it.next();
            for (Iterator<String> methods = path.getValue().fieldNames(); methods.hasNext(); ) {
                String method = methods.next();
                if (!method.equals("parameters")) {
                    documented.add(method + " " + path.getKey());
                }
            }
        }
        Set<String> routed = new HashSet<>();
        for (Route route : routes(dir).all()) {
            routed.add(route.method() + " " + route.path());
        }

        assertThat(routed).isEqualTo(documented);
    }

    @Test
    void openRoutesAreMarkedOpenInTheDocument(@TempDir Path dir) throws Exception {
        JsonNode paths = OpenApiDocument.parse(ApiServer.spec()).path("paths");
        for (Route route : routes(dir).all()) {
            JsonNode security = paths.path(route.path()).path(route.method()).path("security");
            assertThat(security.isArray() && security.isEmpty())
                    .as(route.method() + " " + route.path())
                    .isEqualTo(route.open());
        }
    }

    private static ApiRoutes routes(Path dir) throws Exception {
        MarmotConfig config = MarmotConfig.parse("");
        LocalBackend backend = new LocalBackend(
                ConfigSource.fixed(config),
                new ServerStore(dir.resolve("servers.json")),
                "0123456789abcdef0123456789abcdef".getBytes(StandardCharsets.UTF_8),
                Clock.systemUTC());
        return new ApiRoutes(backend, () -> "", ApiServer.spec());
    }
}
