package marmot.domain.server;

import java.util.List;
import java.util.Map;

public record DesiredServer(
        String id,
        String clientProjectId,
        String image,
        DesiredState desiredState,
        int port,
        String containerName,
        int rconPort,
        String rconPassword,
        String serverType,
        String version,
        boolean proxy,
        int memoryMb,
        Map<String, String> extraEnv,
        String template,
        List<String> templateLayers,
        boolean standby,
        boolean prepared,
        List<String> templateArtifacts,
        List<String> templateMaps,
        String templateMapMode,
        boolean exposed) {
    public DesiredServer {
        extraEnv = extraEnv == null ? Map.of() : Map.copyOf(extraEnv);
        template = template == null ? "" : template;
        templateLayers = templateLayers == null ? List.of() : List.copyOf(templateLayers);
        templateArtifacts = templateArtifacts == null ? List.of() : List.copyOf(templateArtifacts);
        templateMaps = templateMaps == null ? List.of() : List.copyOf(templateMaps);
        templateMapMode = templateMapMode == null ? "" : templateMapMode;
    }

    public boolean hasRcon() {
        return rconPort > 0 && !rconPassword.isBlank();
    }

    public boolean isDynamic() {
        return !template.isBlank();
    }

    public enum DesiredState {
        RUNNING,
        STOPPED
    }
}
