package marmot.files.server;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import marmot.adapter.docker.run.ContainerUser;
import marmot.config.ServerOperator;

public final class OpsFile {
    public static final String NAME = "ops.json";
    private static final Pattern PLAYER_NAME = Pattern.compile("[A-Za-z0-9_]{1,16}");
    private static final Pattern UUID =
            Pattern.compile("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");
    private static final Duration CHOWN_TIMEOUT = Duration.ofSeconds(10);

    private OpsFile() {}

    public static boolean usable(List<ServerOperator> operators) {
        return !operators.isEmpty() && operators.stream().allMatch(OpsFile::valid);
    }

    public static String json(List<ServerOperator> operators) {
        return operators.stream()
                .map(op -> "  {\n    \"uuid\": \"" + op.uuid() + "\",\n    \"name\": \"" + op.name()
                        + "\",\n    \"level\": 4,\n    \"bypassesPlayerLimit\": false\n  }")
                .collect(Collectors.joining(",\n", "[\n", "\n]\n"));
    }

    public static void write(Path dataDir, List<ServerOperator> operators) throws IOException, InterruptedException {
        Path temp = dataDir.resolve(NAME + ".marmot");
        Files.writeString(temp, json(operators));
        ContainerUser.chown(temp, CHOWN_TIMEOUT);
        Files.move(temp, dataDir.resolve(NAME), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }

    private static boolean valid(ServerOperator operator) {
        return operator.name() != null
                && PLAYER_NAME.matcher(operator.name()).matches()
                && operator.uuid() != null
                && UUID.matcher(operator.uuid()).matches();
    }
}
