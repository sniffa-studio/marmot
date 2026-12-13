package marmot.application.reconcile.decide.rule;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.Optional;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import marmot.application.reconcile.decide.failure.RestartHung;
import marmot.application.reconcile.decide.failure.StopCrashLoop;
import marmot.application.reconcile.decide.failure.WaitFailed;
import marmot.application.reconcile.decide.lifecycle.HoldPrepared;
import marmot.application.reconcile.decide.lifecycle.HoldSpare;
import marmot.application.reconcile.decide.lifecycle.Recreate;
import marmot.application.reconcile.decide.lifecycle.Stop;
import marmot.application.reconcile.decide.policy.Decision;
import marmot.application.reconcile.decide.policy.ServerPolicy;
import marmot.application.reconcile.decide.start.AwaitStartup;
import marmot.application.reconcile.decide.start.ConfirmRunning;
import marmot.application.reconcile.decide.start.StartNextRound;
import marmot.application.reconcile.decide.start.StartOrRetry;
import marmot.application.reconcile.observe.Observation;
import marmot.application.reconcile.observe.Probes;
import marmot.domain.container.ContainerSnapshot;
import marmot.domain.retry.RetryVerdict;
import marmot.domain.round.RoundEnd;
import marmot.domain.server.DesiredServer;
import marmot.testdata.DesiredServers;

class StandardPolicyTest {
    private static final ServerPolicy POLICY = StandardPolicy.create();

    private static final RetryVerdict.Start FIRST_START = new RetryVerdict.Start(1, false);
    private static final RetryVerdict.Wait WAITING = new RetryVerdict.Wait(1_000, false);

    private static final DesiredServer STATIC = DesiredServers.aServer().build();
    private static final DesiredServer STOPPED =
            DesiredServers.aServer().stopped().build();
    private static final DesiredServer ROUND =
            DesiredServers.aServer().template("pillarsoffortune").build();
    private static final DesiredServer PREPARED_ROUND =
            DesiredServers.from(ROUND).prepared(true).build();
    private static final DesiredServer SPARE =
            DesiredServers.from(ROUND).standby(true).build();

    private static final ContainerSnapshot MISSING = ContainerSnapshot.MISSING;
    private static final ContainerSnapshot RUNNING = new ContainerSnapshot(true, true, 0, "spec");
    private static final ContainerSnapshot PAUSED = new ContainerSnapshot(true, true, 0, "spec", 0, true);
    private static final ContainerSnapshot EXITED =
            new ContainerSnapshot(true, false, 0, "spec", 0, false, Instant.parse("2026-12-08T00:00:00Z"));

    private record Answer<T>(T value) {}

    private record FixedProbes(
            @Nullable Answer<Optional<String>> crashLoopValue,
            @Nullable Answer<Boolean> driftedValue,
            @Nullable Answer<Boolean> answeredValue,
            @Nullable Answer<Boolean> hungValue,
            @Nullable Answer<Optional<RoundEnd>> roundEndValue,
            @Nullable Answer<RetryVerdict> retryValue)
            implements Probes {
        static FixedProbes none() {
            return new FixedProbes(null, null, null, null, null, null);
        }

        static FixedProbes healthy() {
            return none().crashLoopIs(Optional.empty()).driftedIs(false);
        }

        FixedProbes crashLoopIs(Optional<String> value) {
            return new FixedProbes(
                    new Answer<>(value), driftedValue, answeredValue, hungValue, roundEndValue, retryValue);
        }

        FixedProbes driftedIs(boolean value) {
            return new FixedProbes(
                    crashLoopValue, new Answer<>(value), answeredValue, hungValue, roundEndValue, retryValue);
        }

        FixedProbes answeredIs(boolean value) {
            return new FixedProbes(
                    crashLoopValue, driftedValue, new Answer<>(value), hungValue, roundEndValue, retryValue);
        }

        FixedProbes hungIs(boolean value) {
            return new FixedProbes(
                    crashLoopValue, driftedValue, answeredValue, new Answer<>(value), roundEndValue, retryValue);
        }

        FixedProbes roundEndIs(Optional<RoundEnd> value) {
            return new FixedProbes(
                    crashLoopValue, driftedValue, answeredValue, hungValue, new Answer<>(value), retryValue);
        }

        FixedProbes retryIs(RetryVerdict value) {
            return new FixedProbes(
                    crashLoopValue, driftedValue, answeredValue, hungValue, roundEndValue, new Answer<>(value));
        }

        private static <T> T asked(@Nullable Answer<T> answer, String probe) {
            if (answer == null) {
                throw new AssertionError("the policy must not ask " + probe + " here");
            }
            return answer.value();
        }

        @Override
        public Optional<String> crashLoop() {
            return asked(crashLoopValue, "crashLoop");
        }

        @Override
        public boolean drifted() {
            return asked(driftedValue, "drifted");
        }

        @Override
        public boolean answered() {
            return asked(answeredValue, "answered");
        }

        @Override
        public boolean hung() {
            return asked(hungValue, "hung");
        }

        @Override
        public Optional<RoundEnd> roundEnd() {
            return asked(roundEndValue, "roundEnd");
        }

        @Override
        public RetryVerdict retry() {
            return asked(retryValue, "retry");
        }
    }

    static Stream<Arguments> cases() {
        return Stream.of(
                row("stopped server is stopped", STOPPED, RUNNING, FixedProbes.none(), new Stop()),
                row("stopped server without container is stopped", STOPPED, MISSING, FixedProbes.none(), new Stop()),
                row(
                        "prepared round without container waits",
                        PREPARED_ROUND,
                        MISSING,
                        FixedProbes.none(),
                        new HoldPrepared()),
                row(
                        "crash loop beats everything else while running",
                        STATIC,
                        RUNNING,
                        FixedProbes.none().crashLoopIs(Optional.of("5 restarts")),
                        new StopCrashLoop("5 restarts")),
                row("drift recreates", STATIC, RUNNING, FixedProbes.healthy().driftedIs(true), new Recreate()),
                row(
                        "frozen spare that is wanted now is thawed",
                        ROUND,
                        PAUSED,
                        FixedProbes.healthy(),
                        new ConfirmRunning(true)),
                row("frozen spare stays frozen", SPARE, PAUSED, FixedProbes.healthy(), new HoldSpare()),
                row(
                        "running but not answering yet waits for startup",
                        STATIC,
                        RUNNING,
                        FixedProbes.healthy().answeredIs(false),
                        new AwaitStartup()),
                row(
                        "ready spare gets frozen",
                        SPARE,
                        RUNNING,
                        FixedProbes.healthy().answeredIs(true),
                        new HoldSpare()),
                row(
                        "answering server that went silent is restarted",
                        STATIC,
                        RUNNING,
                        FixedProbes.healthy().answeredIs(true).hungIs(true),
                        new RestartHung()),
                row(
                        "healthy answering server is confirmed",
                        STATIC,
                        RUNNING,
                        FixedProbes.healthy().answeredIs(true).hungIs(false),
                        new ConfirmRunning(false)),
                row(
                        "finished round starts the next one",
                        ROUND,
                        EXITED,
                        FixedProbes.none().roundEndIs(Optional.of(RoundEnd.FINISHED)),
                        new StartNextRound()),
                row(
                        "round stopped by a reboot resumes",
                        ROUND,
                        EXITED,
                        FixedProbes.none()
                                .roundEndIs(Optional.of(RoundEnd.INTERRUPTED_BY_REBOOT))
                                .retryIs(FIRST_START),
                        new StartOrRetry(FIRST_START, true)),
                row(
                        "missing static server is started",
                        STATIC,
                        MISSING,
                        FixedProbes.none().roundEndIs(Optional.empty()).retryIs(FIRST_START),
                        new StartOrRetry(FIRST_START, false)),
                row(
                        "prepared round whose container exists is handled like any round",
                        PREPARED_ROUND,
                        EXITED,
                        FixedProbes.none().roundEndIs(Optional.empty()).retryIs(FIRST_START),
                        new StartOrRetry(FIRST_START, false)),
                row(
                        "too many failures wait out the pause",
                        STATIC,
                        MISSING,
                        FixedProbes.none().roundEndIs(Optional.empty()).retryIs(WAITING),
                        new WaitFailed(WAITING)));
    }

    private static Arguments row(
            String name, DesiredServer server, ContainerSnapshot container, Probes probes, Decision expected) {
        return Arguments.of(name, new Observation(server, container), probes, expected);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("cases")
    void decides(String name, Observation observation, Probes probes, Decision expected) {
        assertThat(POLICY.decide(observation, probes)).isEqualTo(expected);
    }
}
