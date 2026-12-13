package marmot.domain.health;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

public record RestartHistory(int total, List<Instant> restarts) {

    public RestartHistory {
        restarts = List.copyOf(restarts);
    }

    public static RestartHistory startingAt(int total) {
        return new RestartHistory(total, List.of());
    }

    public RestartHistory observe(int newTotal, Instant now, Duration window) {
        List<Instant> kept = new ArrayList<>(newTotal < total ? List.of() : restarts);
        for (int added = total; added < newTotal; added++) {
            kept.add(now);
        }
        Instant oldest = now.minus(window);
        kept.removeIf(restart -> restart.isBefore(oldest));
        return new RestartHistory(newTotal, kept);
    }

    public int recent() {
        return restarts.size();
    }
}
