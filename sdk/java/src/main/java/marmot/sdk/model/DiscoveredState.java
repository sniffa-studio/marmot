// Generated from api/openapi.yaml by tools/sdk/generate.py. Do not edit.
package marmot.sdk.model;

public enum DiscoveredState {
    RUNNING("running"),
    STARTING("starting"),
    STOPPED("stopped"),
    ASLEEP("asleep"),
    FAILED("failed"),
    UNRECOGNIZED("");

    private final String value;

    DiscoveredState(String value) {
        this.value = value;
    }

    public String value() {
        return value;
    }

    public static DiscoveredState fromJson(String value) {
        for (DiscoveredState candidate : values()) {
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
