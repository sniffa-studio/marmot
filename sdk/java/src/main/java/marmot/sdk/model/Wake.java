// Generated from api/openapi.yaml by tools/sdk/generate.py. Do not edit.
package marmot.sdk.model;

import java.util.LinkedHashMap;
import java.util.Map;
import marmot.sdk.internal.Json;

public record Wake(
        String server,
        String player,
        String uuid) {

    public static Wake fromJson(Object source) {
        Map<String, Object> json = Json.object(source, "Wake");
        return new Wake(
                Json.string(json, "server", true),
                Json.string(json, "player", false),
                Json.string(json, "uuid", false));
    }

    public Map<String, Object> toJson() {
        Map<String, Object> json = new LinkedHashMap<>();
        if (server != null) {
            json.put("server", server);
        }
        if (player != null) {
            json.put("player", player);
        }
        if (uuid != null) {
            json.put("uuid", uuid);
        }
        return json;
    }

    public static Builder builder() {
        return new Builder();
    }

    public static final class Builder {
        private String server;
        private String player;
        private String uuid;

        private Builder() {}

        public Builder server(String server) {
            this.server = server;
            return this;
        }

        public Builder player(String player) {
            this.player = player;
            return this;
        }

        public Builder uuid(String uuid) {
            this.uuid = uuid;
            return this;
        }

        public Wake build() {
            if (server == null) {
                throw new IllegalStateException("Wake needs server");
            }
            return new Wake(server, player, uuid);
        }
    }
}
