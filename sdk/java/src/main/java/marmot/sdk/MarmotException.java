package marmot.sdk;

public class MarmotException extends RuntimeException {
    private final int status;

    public MarmotException(int status, String message) {
        super(message);
        this.status = status;
    }

    public MarmotException(int status, String message, Throwable cause) {
        super(message, cause);
        this.status = status;
    }

    public static MarmotException of(int status, String message) {
        return switch (status) {
            case 400 -> new InvalidRequest(message);
            case 401 -> new Unauthorized(message);
            case 404 -> new NotFound(message);
            case 409 -> new Conflict(message);
            case 504 -> new TimedOut(message);
            default -> new MarmotException(status, message);
        };
    }

    public int status() {
        return status;
    }

    public static final class InvalidRequest extends MarmotException {
        public InvalidRequest(String message) {
            super(400, message);
        }
    }

    public static final class Unauthorized extends MarmotException {
        public Unauthorized(String message) {
            super(401, message);
        }
    }

    public static final class NotFound extends MarmotException {
        public NotFound(String message) {
            super(404, message);
        }
    }

    public static final class Conflict extends MarmotException {
        public Conflict(String message) {
            super(409, message);
        }
    }

    public static final class TimedOut extends MarmotException {
        public TimedOut(String message) {
            super(504, message);
        }
    }
}
