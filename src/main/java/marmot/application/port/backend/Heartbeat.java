package marmot.application.port.backend;

import java.util.List;
import marmot.host.HostCapacity;
import org.jspecify.annotations.Nullable;

public record Heartbeat(
        String nodeId, int serverCount, HostCapacity.@Nullable Snapshot capacity, @Nullable List<String> templates) {
    public static Heartbeat of(String nodeId, int serverCount) {
        return new Heartbeat(nodeId, serverCount, null, null);
    }
}
