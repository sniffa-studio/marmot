package marmot.application.reconcile.observe;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import marmot.application.port.runtime.LivenessCheck;
import marmot.domain.health.HangClock;
import marmot.domain.health.HangRule;
import marmot.domain.server.DesiredServer;

public final class HangProbe {
    public static final Duration LIMIT = HangRule.DEFAULT.limit();

    public static final Duration PROBE_EVERY = HangRule.DEFAULT.probeEvery();

    public static final HangProbe OFF = new HangProbe(server -> true, Clock.systemUTC());

    private final LivenessCheck liveness;
    private final Clock clock;
    private final Map<String, HangClock> armed = new ConcurrentHashMap<>();

    public HangProbe(LivenessCheck liveness, Clock clock) {
        this.liveness = liveness;
        this.clock = clock;
    }

    public boolean hung(DesiredServer server) {
        if (!watched(server)) {
            return false;
        }
        Instant now = clock.instant();
        HangClock watched = armed.get(server.id());
        if (!HangRule.DEFAULT.mayProbe(watched, now)) {
            return false;
        }
        if (liveness.answers(server)) {
            armed.put(server.id(), HangClock.answeredAt(now));
            return false;
        }
        if (watched == null) {
            return false;
        }
        HangClock silent = watched.silent();
        armed.put(server.id(), silent);
        return HangRule.DEFAULT.hung(silent, now);
    }

    static boolean watched(DesiredServer server) {
        return server.proxy() ? server.port() > 0 : server.hasRcon();
    }

    public Duration silentFor(String serverId) {
        HangClock watched = armed.get(serverId);
        return watched == null ? Duration.ZERO : watched.silentFor(clock.instant());
    }

    public void forget(String serverId) {
        armed.remove(serverId);
    }
}
