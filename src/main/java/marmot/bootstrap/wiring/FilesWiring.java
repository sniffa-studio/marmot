package marmot.bootstrap.wiring;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import marmot.adapter.status.JsonStatusRepository;
import marmot.config.MarmotConfig;
import marmot.files.directory.ServerDirectories;

public record FilesWiring(ServerDirectories directories, JsonStatusRepository status) {

    public static FilesWiring create(MarmotConfig config) throws IOException {
        for (Path directory : List.of(
                config.serversDir(),
                config.runDir(),
                config.templatesDir(),
                config.artifactsDir(),
                config.paperCacheDir(),
                config.serverCacheDir(),
                config.stateDir())) {
            Files.createDirectories(directory);
        }
        ServerDirectories directories = new ServerDirectories(
                config.serversDir().toString(),
                config.runDir().toString(),
                config.templatesDir().toString(),
                config.linkTemplateJars(),
                config.artifactsDir().toString());
        return new FilesWiring(directories, new JsonStatusRepository(config.stateDir().resolve("status.json")));
    }
}
