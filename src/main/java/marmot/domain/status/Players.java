package marmot.domain.status;

public record Players(int online, int max) {
    public static final Players UNKNOWN = new Players(0, 0);
}
