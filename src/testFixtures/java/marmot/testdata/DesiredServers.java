package marmot.testdata;

import java.util.List;
import java.util.Map;
import marmot.domain.server.DesiredServer;
import marmot.domain.server.DesiredServer.DesiredState;

public final class DesiredServers {
    private String id = "srv1";
    private String clientProjectId = "proj1";
    private String image = "img";
    private DesiredState desiredState = DesiredState.RUNNING;
    private int port = 25565;
    private String containerName = "server-1";
    private int rconPort;
    private String rconPassword = "";
    private String serverType = "PAPER";
    private String version = "LATEST";
    private boolean proxy;
    private int memoryMb;
    private Map<String, String> extraEnv = Map.of();
    private String template = "";
    private List<String> templateLayers = List.of();
    private boolean standby;
    private boolean prepared;
    private List<String> templateArtifacts = List.of();
    private List<String> templateMaps = List.of();
    private String templateMapMode = "";
    private boolean exposed;

    private DesiredServers() {}

    public static DesiredServers aServer() {
        return new DesiredServers();
    }

    public static DesiredServers from(DesiredServer server) {
        return aServer()
                .id(server.id())
                .clientProjectId(server.clientProjectId())
                .image(server.image())
                .desiredState(server.desiredState())
                .port(server.port())
                .containerName(server.containerName())
                .rconPort(server.rconPort())
                .rconPassword(server.rconPassword())
                .serverType(server.serverType())
                .version(server.version())
                .proxy(server.proxy())
                .memoryMb(server.memoryMb())
                .extraEnv(server.extraEnv())
                .template(server.template())
                .templateLayers(server.templateLayers())
                .standby(server.standby())
                .prepared(server.prepared())
                .templateArtifacts(server.templateArtifacts())
                .templateMaps(server.templateMaps())
                .templateMapMode(server.templateMapMode())
                .exposed(server.exposed());
    }

    public DesiredServers id(String id) {
        this.id = id;
        return this;
    }

    public DesiredServers clientProjectId(String clientProjectId) {
        this.clientProjectId = clientProjectId;
        return this;
    }

    public DesiredServers image(String image) {
        this.image = image;
        return this;
    }

    public DesiredServers desiredState(DesiredState desiredState) {
        this.desiredState = desiredState;
        return this;
    }

    public DesiredServers running() {
        return desiredState(DesiredState.RUNNING);
    }

    public DesiredServers stopped() {
        return desiredState(DesiredState.STOPPED);
    }

    public DesiredServers port(int port) {
        this.port = port;
        return this;
    }

    public DesiredServers containerName(String containerName) {
        this.containerName = containerName;
        return this;
    }

    public DesiredServers rconPort(int rconPort) {
        this.rconPort = rconPort;
        return this;
    }

    public DesiredServers rconPassword(String rconPassword) {
        this.rconPassword = rconPassword;
        return this;
    }

    public DesiredServers serverType(String serverType) {
        this.serverType = serverType;
        return this;
    }

    public DesiredServers version(String version) {
        this.version = version;
        return this;
    }

    public DesiredServers proxy(boolean proxy) {
        this.proxy = proxy;
        return this;
    }

    public DesiredServers memoryMb(int memoryMb) {
        this.memoryMb = memoryMb;
        return this;
    }

    public DesiredServers extraEnv(Map<String, String> extraEnv) {
        this.extraEnv = extraEnv;
        return this;
    }

    public DesiredServers template(String template) {
        this.template = template;
        return this;
    }

    public DesiredServers templateLayers(List<String> templateLayers) {
        this.templateLayers = templateLayers;
        return this;
    }

    public DesiredServers standby(boolean standby) {
        this.standby = standby;
        return this;
    }

    public DesiredServers prepared(boolean prepared) {
        this.prepared = prepared;
        return this;
    }

    public DesiredServers templateArtifacts(List<String> templateArtifacts) {
        this.templateArtifacts = templateArtifacts;
        return this;
    }

    public DesiredServers templateMaps(List<String> templateMaps) {
        this.templateMaps = templateMaps;
        return this;
    }

    public DesiredServers exposed(boolean exposed) {
        this.exposed = exposed;
        return this;
    }

    public DesiredServers templateMapMode(String templateMapMode) {
        this.templateMapMode = templateMapMode;
        return this;
    }

    public DesiredServer build() {
        return new DesiredServer(
                id,
                clientProjectId,
                image,
                desiredState,
                port,
                containerName,
                rconPort,
                rconPassword,
                serverType,
                version,
                proxy,
                memoryMb,
                extraEnv,
                template,
                templateLayers,
                standby,
                prepared,
                templateArtifacts,
                templateMaps,
                templateMapMode,
                exposed);
    }
}
