// Generated from api/openapi.yaml by tools/sdk/generate.py. Do not edit.
package marmot.sdk.model;

/** asleep is stopped because nobody played for sleep-after; a wake or a change to running starts it again */
public enum State {
    RUNNING("running"),
    STOPPED("stopped"),
    ASLEEP("asleep"),
    UNRECOGNIZED("");

    private final String value;

    State(String value) {
        this.value = value;
    }

    public String value() {
        return value;
    }

    public static State fromJson(String value) {
        for (State candidate : values()) {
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
