package marmot.adapter.status;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import marmot.application.port.storage.StatusRepository;
import marmot.domain.status.ServerStatus;

public final class JsonStatusRepository implements StatusRepository {
    private static final Logger LOGGER = LoggerFactory.getLogger(JsonStatusRepository.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final Map<String, ServerStatus> statuses = new ConcurrentHashMap<>();

    private final Path file;

    public JsonStatusRepository() {
        this.file = null;
    }

    public JsonStatusRepository(Path file) {
        this.file = file;
        load();
    }

    @Override
    public ServerStatus get(String serverId) {
        return statuses.get(serverId);
    }

    @Override
    public void update(String serverId, ServerStatus status) {
        ServerStatus previous = statuses.put(serverId, status);

        if (!Objects.equals(previous, status)) {
            save();
        }
    }

    @Override
    public void remove(String serverId) {
        if (statuses.remove(serverId) != null) {
            save();
        }
    }

    private void load() {
        if (file == null || !Files.exists(file)) {
            return;
        }
        try {
            Map<String, ServerStatus> loaded =
                    MAPPER.readValue(Files.readAllBytes(file), new TypeReference<Map<String, ServerStatus>>() {});
            statuses.putAll(loaded);
            LOGGER.info("restored retry state for {} server(s) from {}", loaded.size(), file);
        } catch (Exception e) {
            LOGGER.warn("could not read {}, starting with empty retry state", file, e);
        }
    }

    private synchronized void save() {
        if (file == null) {
            return;
        }
        try {
            Path parent = file.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Path temp = file.resolveSibling(file.getFileName() + ".tmp");
            Files.write(temp, MAPPER.writeValueAsBytes(statuses));
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("could not persist retry state to {} - it will not survive a restart", file, e);
        }
    }
}
