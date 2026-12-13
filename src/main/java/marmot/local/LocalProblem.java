package marmot.local;

import java.io.Serial;

public final class LocalProblem extends RuntimeException {
    @Serial
    private static final long serialVersionUID = 1L;

    public enum Kind {
        NOT_FOUND,
        CONFLICT,
        INVALID,
        TIMEOUT
    }

    private final Kind kind;

    public LocalProblem(Kind kind, String message) {
        super(message);
        this.kind = kind;
    }

    public Kind kind() {
        return kind;
    }

    static LocalProblem notFound(String name) {
        return new LocalProblem(Kind.NOT_FOUND, "no server named " + name);
    }
}
