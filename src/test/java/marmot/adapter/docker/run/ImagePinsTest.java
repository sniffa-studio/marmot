package marmot.adapter.docker.run;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Map;
import org.junit.jupiter.api.Test;
import marmot.domain.container.ContainerSpec;
import marmot.domain.container.ImagePins;
import marmot.domain.container.ResourceLimits;

class ImagePinsTest {
    @Test
    void anImageWithoutATagGetsThePinnedOne() {
        assertEquals("itzg/minecraft-server:2026.10.0-java25", ImagePins.DEFAULT.resolve("itzg/minecraft-server"));
        assertEquals("itzg/mc-proxy:2026.10.1-java25", ImagePins.DEFAULT.resolve("itzg/mc-proxy"));
    }

    @Test
    void anImageThatNamesItsTagKeepsIt() {
        assertEquals("eclipse-temurin:25-jre", ImagePins.DEFAULT.resolve("eclipse-temurin:25-jre"));
        assertEquals("itzg/minecraft-server:java21", ImagePins.DEFAULT.resolve("itzg/minecraft-server:java21"));
        assertEquals(
                "registry.local:5000/itzg/minecraft-server",
                new ImagePins(Map.of()).resolve("registry.local:5000/itzg/minecraft-server"));
    }

    @Test
    void configCanOverrideOrTurnPinsOff() {
        assertEquals(ImagePins.DEFAULT, ImagePins.parse(""));
        assertEquals("itzg/minecraft-server", ImagePins.parse("off").resolve("itzg/minecraft-server"));
        assertEquals(
                "itzg/minecraft-server:java25",
                ImagePins.parse("itzg/minecraft-server=java25").resolve("itzg/minecraft-server"));
    }

    @Test
    void theRunCommandUsesThePinnedImageButKeepsTheFingerprint() {
        ContainerSpec spec = new ContainerSpec(
                "race-1",
                "itzg/minecraft-server",
                25566,
                25565,
                0,
                null,
                "PAPER",
                "LATEST",
                false,
                "/var/lib/marmot/servers/race-1",
                0,
                Map.of());
        String pinned = ImagePins.DEFAULT.resolve(spec.image());

        var command = RunCommand.build(spec, "", ResourceLimits.NONE, pinned);

        assertEquals(pinned, command.getLast());
        assertEquals(RunCommand.SPEC_LABEL + "=" + spec.fingerprint(), command.get(command.indexOf("--label") + 1));
    }
}
