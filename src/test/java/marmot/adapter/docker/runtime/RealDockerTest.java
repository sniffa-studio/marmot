package marmot.adapter.docker.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.github.dockerjava.api.model.RestartPolicy;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.startupcheck.OneShotStartupCheckStrategy;
import org.testcontainers.containers.startupcheck.StartupCheckStrategy;
import org.testcontainers.containers.wait.strategy.AbstractWaitStrategy;
import org.testcontainers.junit.jupiter.Testcontainers;
import marmot.adapter.host.BootTime;
import marmot.adapter.minecraft.PortReadiness;
import marmot.domain.container.ContainerSnapshot;
import marmot.health.RestartWindow;

@Testcontainers(disabledWithoutDocker = true)
class RealDockerTest {
    private static final String IMAGE = "alpine:3.22";

    private static final Duration PATIENCE = Duration.ofSeconds(60);

    private final DockerApiRuntime docker =
            new DockerApiRuntime(new DockerCliRuntime(List.of()), DockerApiRuntime.DEFAULT_SOCKET);

    @Test
    void aContainerThatExitsZeroCountsAsStoppedCleanlyAfterTheBoot() throws Exception {
        try (GenericContainer<?> container = oneShot("exit 0")) {
            container.start();

            ContainerSnapshot snapshot = inspect(container);

            assertTrue(snapshot.stoppedCleanly());
            assertFalse(snapshot.stoppedBefore(BootTime.read()), "it stopped after this machine came up");
            assertTrue(snapshot.stoppedBefore(Instant.now().plusSeconds(1)));
        }
    }

    @Test
    void aContainerThatExitsNonZeroIsNotAFinishedRound() throws Exception {
        try (GenericContainer<?> container = new GenericContainer<>(IMAGE)
                .withCommand("sh", "-c", "exit 3")
                .withStartupCheckStrategy(startsAtOnce())
                .waitingFor(noWait())) {
            container.start();
            await(() -> !inspect(container).running());

            ContainerSnapshot snapshot = inspect(container);

            assertEquals(3, snapshot.exitCode());
            assertFalse(snapshot.stoppedCleanly());
        }
    }

    @Test
    void dockerRestartsAreSeenByTheWindow() throws Exception {
        try (GenericContainer<?> container = new GenericContainer<>(IMAGE)
                .withCommand("sh", "-c", "exit 1")
                .withCreateContainerCmdModifier(
                        create -> create.getHostConfig().withRestartPolicy(RestartPolicy.onFailureRestart(3)))
                .withStartupCheckStrategy(startsAtOnce())
                .waitingFor(noWait())) {
            RestartWindow window = new RestartWindow(Clock.systemUTC());
            container.start();
            window.recent(name(container), 0);

            await(() -> inspect(container).restartCount() == 3);

            assertEquals(3, window.recent(name(container), inspect(container).restartCount()));
        }
    }

    @Test
    void aPublishedPortWithNothingBehindItIsNotReady() {
        try (GenericContainer<?> container = new GenericContainer<>(IMAGE)
                .withCommand("sleep", "120")
                .withExposedPorts(25565)
                .waitingFor(noWait())) {
            container.start();

            assertFalse(PortReadiness.accepts(container.getMappedPort(25565)));
        }
    }

    @Test
    void aPublishedPortThatAnswersTheStatusPingIsReady() throws Exception {
        try (GenericContainer<?> container = new GenericContainer<>(IMAGE)
                .withCommand("sh", "-c", "while true; do printf '\\001\\000' | nc -l -p 25565; done")
                .withExposedPorts(25565)
                .waitingFor(noWait())) {
            container.start();
            int port = container.getMappedPort(25565);

            await(() -> PortReadiness.accepts(port));
        }
    }

    private GenericContainer<?> oneShot(String script) {
        return new GenericContainer<>(IMAGE)
                .withCommand("sh", "-c", script)
                .withStartupCheckStrategy(new OneShotStartupCheckStrategy().withTimeout(PATIENCE))
                .waitingFor(noWait());
    }

    private ContainerSnapshot inspect(GenericContainer<?> container) throws Exception {
        String name = name(container);
        return docker.inspectAll(List.of(name)).get(name);
    }

    private static String name(GenericContainer<?> container) {
        return container.getContainerName().replaceFirst("^/", "");
    }

    private static StartupCheckStrategy startsAtOnce() {
        return new StartupCheckStrategy() {
            @Override
            public StartupStatus checkStartupState(com.github.dockerjava.api.DockerClient client, String id) {
                return StartupStatus.SUCCESSFUL;
            }
        };
    }

    private static AbstractWaitStrategy noWait() {
        return new AbstractWaitStrategy() {
            @Override
            protected void waitUntilReady() {}
        };
    }

    @FunctionalInterface
    private interface Check {
        boolean holds() throws Exception;
    }

    private static void await(Check check) throws Exception {
        Awaitility.await().atMost(PATIENCE).pollInterval(Duration.ofMillis(250)).until(check::holds);
    }
}
