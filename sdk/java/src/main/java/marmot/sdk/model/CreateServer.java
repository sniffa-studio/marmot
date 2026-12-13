// Generated from api/openapi.yaml by tools/sdk/generate.py. Do not edit.
package marmot.sdk.model;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import marmot.sdk.internal.Json;

public record CreateServer(
        String name,
        String image,
        String type,
        String version,
        Integer port,
        Integer memoryMb,
        Map<String, String> env,
        State state,
        Boolean rcon,
        Integer rconPort,
        Boolean exposed,
        String template,
        List<String> layers,
        String sleepAfter) {

    public static CreateServer fromJson(Object source) {
        Map<String, Object> json = Json.object(source, "CreateServer");
        return new CreateServer(
                Json.string(json, "name", true),
                Json.string(json, "image", false),
                Json.string(json, "type", false),
                Json.string(json, "version", false),
                Json.integer(json, "port", true),
                Json.integer(json, "memoryMb", false),
                Json.stringMap(json, "env", false),
                Json.map(json, "state", false, value -> State.fromJson(Json.asString(value, "state"))),
                Json.bool(json, "rcon", false),
                Json.integer(json, "rconPort", false),
                Json.bool(json, "exposed", false),
                Json.string(json, "template", false),
                Json.list(json, "layers", false, value -> Json.asString(value, "layers")),
                Json.string(json, "sleepAfter", false));
    }

    public Map<String, Object> toJson() {
        Map<String, Object> json = new LinkedHashMap<>();
        if (name != null) {
            json.put("name", name);
        }
        if (image != null) {
            json.put("image", image);
        }
        if (type != null) {
            json.put("type", type);
        }
        if (version != null) {
            json.put("version", version);
        }
        if (port != null) {
            json.put("port", port);
        }
        if (memoryMb != null) {
            json.put("memoryMb", memoryMb);
        }
        if (env != null) {
            json.put("env", env);
        }
        if (state != null) {
            json.put("state", state.value());
        }
        if (rcon != null) {
            json.put("rcon", rcon);
        }
        if (rconPort != null) {
            json.put("rconPort", rconPort);
        }
        if (exposed != null) {
            json.put("exposed", exposed);
        }
        if (template != null) {
            json.put("template", template);
        }
        if (layers != null) {
            json.put("layers", layers);
        }
        if (sleepAfter != null) {
            json.put("sleepAfter", sleepAfter);
        }
        return json;
    }

    public static Builder builder() {
        return new Builder();
    }

    public static final class Builder {
        private String name;
        private String image;
        private String type;
        private String version;
        private Integer port;
        private Integer memoryMb;
        private Map<String, String> env;
        private State state;
        private Boolean rcon;
        private Integer rconPort;
        private Boolean exposed;
        private String template;
        private List<String> layers;
        private String sleepAfter;

        private Builder() {}

        public Builder name(String name) {
            this.name = name;
            return this;
        }

        public Builder image(String image) {
            this.image = image;
            return this;
        }

        /** The server software, as itzg/minecraft-server or itzg/mc-proxy understand it */
        public Builder type(String type) {
            this.type = type;
            return this;
        }

        public Builder version(String version) {
            this.version = version;
            return this;
        }

        public Builder port(Integer port) {
            this.port = port;
            return this;
        }

        public Builder memoryMb(Integer memoryMb) {
            this.memoryMb = memoryMb;
            return this;
        }

        public Builder env(Map<String, String> env) {
            this.env = env;
            return this;
        }

        public Builder state(State state) {
            this.state = state;
            return this;
        }

        public Builder rcon(Boolean rcon) {
            this.rcon = rcon;
            return this;
        }

        /** Defaults to port + 10000 */
        public Builder rconPort(Integer rconPort) {
            this.rconPort = rconPort;
            return this;
        }

        /** Listen on every interface in online mode instead of on 127.0.0.1 behind a proxy */
        public Builder exposed(Boolean exposed) {
            this.exposed = exposed;
            return this;
        }

        public Builder template(String template) {
            this.template = template;
            return this;
        }

        public Builder layers(List<String> layers) {
            this.layers = layers;
            return this;
        }

        /** Stop the server after it was empty this long, like 45s, 10m or 1h30m, or off */
        public Builder sleepAfter(String sleepAfter) {
            this.sleepAfter = sleepAfter;
            return this;
        }

        public CreateServer build() {
            if (name == null) {
                throw new IllegalStateException("CreateServer needs name");
            }
            if (port == null) {
                throw new IllegalStateException("CreateServer needs port");
            }
            return new CreateServer(name, image, type, version, port, memoryMb, env, state, rcon, rconPort, exposed, template, layers, sleepAfter);
        }
    }
}
