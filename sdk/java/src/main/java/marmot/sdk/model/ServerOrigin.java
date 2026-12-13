// Generated from api/openapi.yaml by tools/sdk/generate.py. Do not edit.
package marmot.sdk.model;

public enum ServerOrigin {
    CONFIG("config"),
    API("api"),
    UNRECOGNIZED("");

    private final String value;

    ServerOrigin(String value) {
        this.value = value;
    }

    public String value() {
        return value;
    }

    public static ServerOrigin fromJson(String value) {
        for (ServerOrigin candidate : values()) {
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
