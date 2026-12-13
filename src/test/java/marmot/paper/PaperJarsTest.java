package marmot.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PaperJarsTest {

    @TempDir
    Path root;

    @Test
    void downloadsOnceAndReusesTheJarForAnHour() {
        FakeSource source = new FakeSource();
        source.offer("26.2", 41, "paper-26.2-41");
        MutableClock clock = new MutableClock();
        PaperJars jars = new PaperJars(root, source, clock);

        Optional<Path> first = jars.jarFor("26.2");
        Optional<Path> second = jars.jarFor("26.2");

        assertEquals(Optional.of(root.resolve("paper-26.2-41.jar")), first);
        assertEquals(first, second);
        assertEquals(1, source.lookups);
        assertEquals(1, source.downloads);

        clock.advance(PaperJars.RECHECK.plusMinutes(1));
        jars.jarFor("26.2");
        assertEquals(2, source.lookups);
        assertEquals(1, source.downloads);
    }

    @Test
    void aNewBuildReplacesTheOldestAndKeepsTwo() {
        FakeSource source = new FakeSource();
        MutableClock clock = new MutableClock();
        PaperJars jars = new PaperJars(root, source, clock);

        for (int build = 1; build <= 4; build++) {
            source.offer("26.2", build, "paper-26.2-" + build);
            jars.jarFor("26.2");
            clock.advance(PaperJars.RECHECK.plusMinutes(1));
        }

        assertFalse(Files.exists(root.resolve("paper-26.2-1.jar")));
        assertFalse(Files.exists(root.resolve("paper-26.2-2.jar")));
        assertTrue(Files.exists(root.resolve("paper-26.2-3.jar")));
        assertTrue(Files.exists(root.resolve("paper-26.2-4.jar")));
    }

    @Test
    void anAotCacheNextToTheJarIsFound() throws IOException {
        Path jar = root.resolve("paper-26.2-41.jar");
        assertTrue(PaperJars.aotCacheOf(jar).isEmpty());

        Files.writeString(root.resolve("paper-26.2-41.aot"), "cache");

        assertEquals(
                root.resolve("paper-26.2-41.aot"), PaperJars.aotCacheOf(jar).orElseThrow());
    }

    @Test
    void anOldJarTakesItsAotCacheWithIt() throws IOException {
        Files.writeString(root.resolve("paper-26.2-1.jar"), "old");
        Files.writeString(root.resolve("paper-26.2-1.aot"), "old cache");
        Files.writeString(root.resolve("paper-26.2-2.jar"), "newer");
        Files.writeString(root.resolve("paper-26.2-2.aot"), "newer cache");
        FakeSource source = new FakeSource();
        source.offer("26.2", 3, "paper-26.2-3");

        new PaperJars(root, source, new MutableClock()).jarFor("26.2");

        assertFalse(Files.exists(root.resolve("paper-26.2-1.aot")));
        assertTrue(Files.exists(root.resolve("paper-26.2-2.aot")));
    }

    @Test
    void whenPaperMcIsDownTheNewestCachedJarIsUsed() throws IOException {
        Files.writeString(root.resolve("paper-26.2-7.jar"), "old");
        Files.writeString(root.resolve("paper-26.2-9.jar"), "newer");
        Files.writeString(root.resolve("paper-26.1-30.jar"), "other version");
        FakeSource source = new FakeSource();
        source.failing = true;

        PaperJars jars = new PaperJars(root, source, new MutableClock());

        assertEquals(Optional.of(root.resolve("paper-26.2-9.jar")), jars.jarFor("26.2"));
        assertEquals(Optional.of(root.resolve("paper-26.2-9.jar")), jars.jarFor("LATEST"));
    }

    @Test
    void withNothingCachedAndPaperMcDownTheImageDownloadsItself() {
        FakeSource source = new FakeSource();
        source.failing = true;

        assertEquals(Optional.empty(), new PaperJars(root, source, new MutableClock()).jarFor("26.2"));
    }

    @Test
    void aDownloadWithTheWrongChecksumIsThrownAway() throws IOException {
        FakeSource source = new FakeSource();
        source.offer("26.2", 41, "paper-26.2-41");
        source.corrupt = true;

        assertEquals(Optional.empty(), new PaperJars(root, source, new MutableClock()).jarFor("26.2"));
        try (var files = Files.list(root)) {
            assertEquals(0, files.count());
        }
    }

    @Test
    void onlyReleaseVersionsAndLatestAreCached() {
        assertTrue(PaperJars.cacheable("26.2"));
        assertTrue(PaperJars.cacheable("1.21.4"));
        assertTrue(PaperJars.cacheable("latest"));
        assertFalse(PaperJars.cacheable("26.2-pre-1"));
        assertFalse(PaperJars.cacheable(""));
        assertFalse(PaperJars.cacheable(null));
    }

    @Test
    void anOddFileNameFromPaperMcIsNotWrittenToDisk() {
        FakeSource source = new FakeSource();
        source.offer("26.2", 41, "../../etc/evil");

        assertEquals(Optional.empty(), new PaperJars(root, source, new MutableClock()).jarFor("26.2"));
        assertEquals(0, source.downloads);
    }

    @Test
    void aSlowLookupForOneVersionDoesNotHoldUpAnother() throws Exception {
        java.util.concurrent.CountDownLatch release = new java.util.concurrent.CountDownLatch(1);
        PaperJars.Source source = new PaperJars.Source() {
            @Override
            public PaperJars.Build latest(String version) throws IOException {
                if (version.equals("26.3")) {
                    try {
                        release.await();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }
                return new PaperJars.Build(
                        version, 1, "paper-" + version + "-1.jar", "https://example.invalid/" + version, null);
            }

            @Override
            public void download(PaperJars.Build build, Path target) throws IOException {
                Files.writeString(target, build.fileName());
            }
        };
        PaperJars jars = new PaperJars(root, source, new MutableClock());
        jars.jarFor("26.2");

        Thread slow = Thread.ofVirtual().start(() -> jars.jarFor("26.3"));
        try {
            Optional<Path> cached = org.junit.jupiter.api.Assertions.assertTimeoutPreemptively(
                    java.time.Duration.ofSeconds(5), () -> jars.jarFor("26.2"));
            assertEquals(Optional.of(root.resolve("paper-26.2-1.jar")), cached);
        } finally {
            release.countDown();
            slow.join();
        }
    }

    private static final class FakeSource implements PaperJars.Source {

        private final List<PaperJars.Build> builds = new ArrayList<>();
        private boolean failing;
        private boolean corrupt;
        private int lookups;
        private int downloads;

        void offer(String version, int id, String baseName) {
            String body = baseName + " contents";
            builds.add(new PaperJars.Build(
                    version, id, baseName + ".jar", "https://example.invalid/" + baseName, sha256(body)));
        }

        @Override
        public PaperJars.Build latest(String version) throws IOException {
            lookups++;
            if (failing || builds.isEmpty()) {
                throw new IOException("unreachable");
            }
            return builds.get(builds.size() - 1);
        }

        @Override
        public void download(PaperJars.Build build, Path target) throws IOException {
            downloads++;
            String body = build.fileName().replace(".jar", "") + " contents";
            Files.writeString(target, corrupt ? body + " but not quite" : body);
        }

        private static String sha256(String body) {
            try {
                return HexFormat.of()
                        .formatHex(MessageDigest.getInstance("SHA-256").digest(body.getBytes(StandardCharsets.UTF_8)));
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        }
    }

    private static final class MutableClock extends Clock {

        private Instant now = Instant.parse("2026-10-14T12:00:00Z");

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
