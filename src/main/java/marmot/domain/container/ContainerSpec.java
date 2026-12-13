package marmot.domain.container;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Map;

public record ContainerSpec(
        String name,
        String image,
        int hostPort,
        int containerPort,
        int rconPort,
        String rconPassword,
        String serverType,
        String version,
        boolean proxy,
        String dataDir,
        int memoryMb,
        Map<String, String> extraEnv,
        String template,
        String paperJar,
        String paperAot,
        boolean exposed) {
    public static final String MINESTOM = "MINESTOM";

    public static final String PAPER = "PAPER";

    public ContainerSpec {
        extraEnv = extraEnv == null ? Map.of() : Map.copyOf(extraEnv);
        template = template == null ? "" : template;
        paperJar = paperJar == null ? "" : paperJar;
        paperAot = paperAot == null ? "" : paperAot;
    }

    public ContainerSpec(
            String name,
            String image,
            int hostPort,
            int containerPort,
            int rconPort,
            String rconPassword,
            String serverType,
            String version,
            boolean proxy,
            String dataDir,
            int memoryMb,
            Map<String, String> extraEnv,
            String template) {
        this(
                name,
                image,
                hostPort,
                containerPort,
                rconPort,
                rconPassword,
                serverType,
                version,
                proxy,
                dataDir,
                memoryMb,
                extraEnv,
                template,
                "",
                "",
                false);
    }

    public ContainerSpec(
            String name,
            String image,
            int hostPort,
            int containerPort,
            int rconPort,
            String rconPassword,
            String serverType,
            String version,
            boolean proxy,
            String dataDir,
            int memoryMb,
            Map<String, String> extraEnv) {
        this(
                name,
                image,
                hostPort,
                containerPort,
                rconPort,
                rconPassword,
                serverType,
                version,
                proxy,
                dataDir,
                memoryMb,
                extraEnv,
                "");
    }

    public ContainerSpec(
            String name,
            String image,
            int hostPort,
            int containerPort,
            int rconPort,
            String rconPassword,
            String serverType,
            String version,
            boolean proxy,
            String dataDir,
            int memoryMb) {
        this(
                name,
                image,
                hostPort,
                containerPort,
                rconPort,
                rconPassword,
                serverType,
                version,
                proxy,
                dataDir,
                memoryMb,
                Map.of(),
                "");
    }

    public ContainerSpec withPaperJar(String hostPath) {
        return withPaperJar(hostPath, "");
    }

    public ContainerSpec withPaperJar(String hostPath, String aotPath) {
        return new ContainerSpec(
                name,
                image,
                hostPort,
                containerPort,
                rconPort,
                rconPassword,
                serverType,
                version,
                proxy,
                dataDir,
                memoryMb,
                extraEnv,
                template,
                hostPath,
                aotPath,
                exposed);
    }

    public ContainerSpec exposedPublicly() {
        return new ContainerSpec(
                name,
                image,
                hostPort,
                containerPort,
                rconPort,
                rconPassword,
                serverType,
                version,
                proxy,
                dataDir,
                memoryMb,
                extraEnv,
                template,
                paperJar,
                paperAot,
                true);
    }

    public boolean usesCachedPaper() {
        return !paperJar.isBlank();
    }

    public boolean usesAotCache() {
        return usesCachedPaper() && !paperAot.isBlank();
    }

    public boolean dynamic() {
        return !template.isBlank();
    }

    public boolean reachableFromOutside() {
        return proxy || exposed;
    }

    public String fingerprint() {
        StringBuilder material = new StringBuilder()
                .append(image)
                .append('\0')
                .append(hostPort)
                .append('\0')
                .append(containerPort)
                .append('\0')
                .append(rconPort)
                .append('\0')
                .append(serverType)
                .append('\0')
                .append(version)
                .append('\0')
                .append(proxy)
                .append('\0')
                .append(dataDir)
                .append('\0')
                .append(memoryMb)
                .append('\0');
        if (proxy) {
            material.append("udp").append('\0');
        }
        if (exposed) {
            material.append("exposed").append('\0');
        }
        extraEnv.entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .forEach(entry -> material.append(entry.getKey())
                        .append('=')
                        .append(entry.getValue())
                        .append('\0'));

        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(material.toString().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest).substring(0, 16);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is required by every Java platform", e);
        }
    }

    public boolean hasRcon() {
        return rconPort > 0 && rconPassword != null && !rconPassword.isBlank();
    }

    public boolean runsOwnJar() {
        return MINESTOM.equals(serverType);
    }
}
