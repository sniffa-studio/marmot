// Generated from api/openapi.yaml by tools/sdk/generate.py. Do not edit.
package marmot.sdk.model;

public enum ServerStatus {
    STARTING("starting"),
    RUNNING("running"),
    STOPPING("stopping"),
    STOPPED("stopped"),
    FAILED("failed"),
    UNRECOGNIZED("");

    private final String value;

    ServerStatus(String value) {
        this.value = value;
    }

    public String value() {
        return value;
    }

    public static ServerStatus fromJson(String value) {
        for (ServerStatus candidate : values()) {
            if (candidate != UNRECOGNIZED && candidate.value.equals(value)) {
                return candidate;
            }
        }
        return UNRECOGNIZED;
    }

    @Override
    public String toString() {
        return value;
    }
}
