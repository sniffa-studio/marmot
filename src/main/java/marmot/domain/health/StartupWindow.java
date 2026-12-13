package marmot.domain.health;

public record StartupWindow(int ticks) {

    public static final StartupWindow DEFAULT = new StartupWindow(9);

    public boolean exhausted(int waitedTicks) {
        return waitedTicks >= ticks;
    }
}
