package marmot.files.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ServerCacheTest {

    @Test
    void onlyPaperServersWithAPlainVersionAreCached() {
        assertEquals(Optional.of("paper-26.2"), ServerCache.key("PAPER", "26.2"));
        assertEquals(Optional.of("paper-latest"), ServerCache.key("paper", "LATEST"));
        assertTrue(ServerCache.key("MINESTOM", "26.2").isEmpty());
        assertTrue(ServerCache.key("PAPER", "../26.2").isEmpty());
        assertTrue(ServerCache.key("PAPER", null).isEmpty());
    }

    @Test
    void aKnownPaperBuildGetsACacheOfItsOwn() {
        assertEquals(
                Optional.of("paper-26.2-41"),
                ServerCache.key("PAPER", "26.2", "/var/lib/marmot/cache/paper/paper-26.2-41.jar"));
        assertEquals(
                Optional.of("paper-26.2-41"),
                ServerCache.key("PAPER", "LATEST", "/var/lib/marmot/cache/paper/paper-26.2-41.jar"));
        assertEquals(Optional.of("paper-26.2"), ServerCache.key("PAPER", "26.2", ""));
        assertEquals(Optional.of("paper-26.2"), ServerCache.key("PAPER", "26.2", "/somewhere/server.jar"));
        assertTrue(ServerCache.key("MINESTOM", "26.2", "/var/lib/marmot/cache/paper/paper-26.2-41.jar")
                .isEmpty());
    }

    @Test
    void onlyVersionNamedLibrariesAreShared(@TempDir Path dir) throws Exception {
        ServerCache cache = new ServerCache(dir.resolve("cache"));
        Path cached = dir.resolve("cache/paper-26.2-41");
        write(cached.resolve("libraries/com/google/guava/guava/33.0/guava-33.0.jar"), "guava");
        write(cached.resolve("libraries/odd/lib.jar"), "odd");
        write(cached.resolve("versions/26.2/paper-26.2.jar"), "patched");
        write(cached.resolve("cache/mojang_26.2.jar"), "mojang");
        Path round = Files.createDirectories(dir.resolve("race-1"));

        assertEquals(4, cache.seed("paper-26.2-41", round));

        assertTrue(Files.isSameFile(
                cached.resolve("libraries/com/google/guava/guava/33.0/guava-33.0.jar"),
                round.resolve("libraries/com/google/guava/guava/33.0/guava-33.0.jar")));
        assertFalse(Files.isSameFile(cached.resolve("libraries/odd/lib.jar"), round.resolve("libraries/odd/lib.jar")));
        assertFalse(Files.isSameFile(
                cached.resolve("versions/26.2/paper-26.2.jar"), round.resolve("versions/26.2/paper-26.2.jar")));
        assertFalse(Files.isSameFile(cached.resolve("cache/mojang_26.2.jar"), round.resolve("cache/mojang_26.2.jar")));
    }

    @Test
    void aRoundThatRewritesItsServerJarLeavesTheCacheAndOtherRoundsAlone(@TempDir Path dir) throws Exception {
        ServerCache cache = new ServerCache(dir.resolve("cache"));
        Path first = dir.resolve("race-1");
        write(first.resolve("versions/26.2/paper-26.2.jar"), "build 41");
        cache.capture("paper-26.2-41", first);
        Path second = Files.createDirectories(dir.resolve("race-2"));
        cache.seed("paper-26.2-41", second);

        Files.writeString(first.resolve("versions/26.2/paper-26.2.jar"), "build 42");

        assertEquals("build 41", Files.readString(dir.resolve("cache/paper-26.2-41/versions/26.2/paper-26.2.jar")));
        assertEquals("build 41", Files.readString(second.resolve("versions/26.2/paper-26.2.jar")));
    }

    @Test
    void librariesAreTheOnlyFilesWithAVersionInTheirPath() {
        assertTrue(ServerCache.versionNamed(Path.of("com/google/guava/guava/33.0/guava-33.0.jar")));
        assertTrue(ServerCache.versionNamed(Path.of("io/netty/netty-codec/4.1.0/netty-codec-4.1.0-linux.jar")));
        assertFalse(ServerCache.versionNamed(Path.of("com/nexomc/lib.jar")));
        assertFalse(ServerCache.versionNamed(Path.of("guava/33.0/guava-33.0.txt")));
        assertFalse(ServerCache.versionNamed(Path.of("guava-33.0.jar")));
    }

    @Test
    void aNewRoundGetsTheFilesTheLastRoundDownloaded(@TempDir Path dir) throws Exception {
        ServerCache cache = new ServerCache(dir.resolve("cache"));
        Path first = dir.resolve("pillarsoffortune-1");
        write(first.resolve("libraries/com/nexomc/lib.jar"), "lib");
        write(first.resolve("versions/26.2/paper-26.2.jar"), "patched");
        write(first.resolve("cache/mojang_26.2.jar"), "mojang");
        write(first.resolve("cache/half.jar.tmp"), "partial");
        write(first.resolve("world/level.dat"), "world");

        assertEquals(3, cache.capture("paper-26.2", first));

        Path next = Files.createDirectories(dir.resolve("pillarsoffortune-2"));
        assertEquals(3, cache.seed("paper-26.2", next));

        assertEquals("lib", Files.readString(next.resolve("libraries/com/nexomc/lib.jar")));
        assertEquals("patched", Files.readString(next.resolve("versions/26.2/paper-26.2.jar")));
        assertEquals("mojang", Files.readString(next.resolve("cache/mojang_26.2.jar")));
        assertFalse(Files.exists(next.resolve("cache/half.jar.tmp")));
        assertFalse(Files.exists(next.resolve("world")));
    }

    @Test
    void filesTheTemplateBringsAreKept(@TempDir Path dir) throws Exception {
        ServerCache cache = new ServerCache(dir.resolve("cache"));
        write(dir.resolve("cache/paper-26.2/libraries/a.jar"), "cached");
        Path round = dir.resolve("round");
        write(round.resolve("libraries/a.jar"), "from template");

        assertEquals(0, cache.seed("paper-26.2", round));
        assertEquals("from template", Files.readString(round.resolve("libraries/a.jar")));
    }

    @Test
    void capturingAgainOnlyAddsWhatIsNew(@TempDir Path dir) throws Exception {
        ServerCache cache = new ServerCache(dir.resolve("cache"));
        Path round = dir.resolve("round");
        write(round.resolve("libraries/a.jar"), "a");
        cache.capture("paper-26.2", round);
        write(round.resolve("libraries/b.jar"), "b");

        assertEquals(1, cache.capture("paper-26.2", round));
        assertTrue(Files.exists(dir.resolve("cache/paper-26.2/libraries/b.jar")));
    }

    @Test
    void anEmptyCacheGivesNothing(@TempDir Path dir) throws Exception {
        Path round = Files.createDirectories(dir.resolve("round"));

        assertEquals(0, new ServerCache(dir.resolve("cache")).seed("paper-26.2", round));
        assertFalse(Files.exists(round.resolve("libraries")));
    }

    private static void write(Path file, String content) throws Exception {
        Files.createDirectories(file.getParent());
        Files.writeString(file, content);
    }
}
