package marmot.application.port.storage;

import org.jspecify.annotations.Nullable;
import marmot.domain.status.ServerStatus;

public interface StatusRepository {
    @Nullable
    ServerStatus get(String serverId);

    void update(String serverId, ServerStatus status);

    void remove(String serverId);
}
