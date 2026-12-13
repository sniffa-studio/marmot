package marmot.sdk;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import marmot.sdk.internal.Transport;
import marmot.sdk.model.Discovery;
import marmot.sdk.model.Node;
import marmot.sdk.model.Wake;
import marmot.sdk.model.Woken;

public final class Marmot {
    private final MarmotApi api;

    private Marmot(MarmotApi api) {
        this.api = api;
    }

    public static Marmot connect(String url, String token) {
        return builder(url).token(token).build();
    }

    public static Builder builder(String url) {
        return new Builder(url);
    }

    public MarmotApi api() {
        return api;
    }

    public Servers servers() {
        return new Servers(api);
    }

    public ServerHandle server(String name) {
        return new ServerHandle(api, name);
    }

    public Node node() {
        return api.getNode();
    }

    public Discovery discovery() {
        return api.discovery();
    }

    public Woken wake(String server) {
        return api.wake(Wake.builder().server(server).build());
    }

    public boolean healthy() {
        try {
            return "ok".equals(api.health().strip());
        } catch (MarmotException e) {
            return false;
        }
    }

    public static final class Builder {
        private final String url;
        private String token;
        private Duration timeout = Duration.ofSeconds(30);
        private HttpClient http;

        private Builder(String url) {
            this.url = url;
        }

        public Builder token(String token) {
            this.token = token;
            return this;
        }

        public Builder timeout(Duration timeout) {
            this.timeout = timeout;
            return this;
        }

        public Builder httpClient(HttpClient http) {
            this.http = http;
            return this;
        }

        public Marmot build() {
            HttpClient client = http != null
                    ? http
                    : HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
            return new Marmot(new MarmotApi(new Transport(client, url, token, timeout)));
        }
    }

    public static final class Servers {
        private final MarmotApi api;

        private Servers(MarmotApi api) {
            this.api = api;
        }

        public List<marmot.sdk.model.Server> list() {
            return api.listServers().servers();
        }

        public marmot.sdk.model.Server create(marmot.sdk.model.CreateServer server) {
            return api.createServer(server);
        }
    }
}
