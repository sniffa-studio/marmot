// Generated from api/openapi.yaml by tools/sdk/generate.py. Do not edit.
package marmot.sdk.model;

import java.util.LinkedHashMap;
import java.util.Map;
import marmot.sdk.internal.Json;

public record Command(
        String command) {

    public static Command fromJson(Object source) {
        Map<String, Object> json = Json.object(source, "Command");
        return new Command(
                Json.string(json, "command", true));
    }

    public Map<String, Object> toJson() {
        Map<String, Object> json = new LinkedHashMap<>();
        if (command != null) {
            json.put("command", command);
        }
        return json;
    }

    public static Builder builder() {
        return new Builder();
    }

    public static final class Builder {
        private String command;

        private Builder() {}

        public Builder command(String command) {
            this.command = command;
            return this;
        }

        public Command build() {
            if (command == null) {
                throw new IllegalStateException("Command needs command");
            }
            return new Command(command);
        }
    }
}
