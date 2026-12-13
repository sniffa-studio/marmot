// Generated from api/openapi.yaml by tools/sdk/generate.py. Do not edit.
package marmot.sdk.model;

import java.util.LinkedHashMap;
import java.util.Map;
import marmot.sdk.internal.Json;

public record UpdateServer(
        State state,
        Integer memoryMb,
        Map<String, String> env,
        String sleepAfter) {

    public static UpdateServer fromJson(Object source) {
        Map<String, Object> json = Json.object(source, "UpdateServer");
        return new UpdateServer(
                Json.map(json, "state", false, value -> State.fromJson(Json.asString(value, "state"))),
                Json.integer(json, "memoryMb", false),
                Json.stringMap(json, "env", false),
                Json.string(json, "sleepAfter", false));
    }

    public Map<String, Object> toJson() {
        Map<String, Object> json = new LinkedHashMap<>();
        if (state != null) {
            json.put("state", state.value());
        }
        if (memoryMb != null) {
            json.put("memoryMb", memoryMb);
        }
        if (env != null) {
            json.put("env", env);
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
        private State state;
        private Integer memoryMb;
        private Map<String, String> env;
        private String sleepAfter;

        private Builder() {}

        public Builder state(State state) {
            this.state = state;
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

        /** Stop the server after it was empty this long, like 45s, 10m or 1h30m, or off */
        public Builder sleepAfter(String sleepAfter) {
            this.sleepAfter = sleepAfter;
            return this;
        }

        public UpdateServer build() {
            return new UpdateServer(state, memoryMb, env, sleepAfter);
        }
    }
}
