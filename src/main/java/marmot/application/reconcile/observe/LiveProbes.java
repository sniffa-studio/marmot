package marmot.application.reconcile.observe;

import java.time.Clock;
import java.util.Optional;
import marmot.common.health.HealthStatus;
import marmot.application.port.storage.StatusRepository;
import marmot.domain.container.ContainerSnapshot;
import marmot.domain.retry.RetryRule;
import marmot.domain.retry.RetryVerdict;
import marmot.domain.round.RoundEnd;
import marmot.domain.round.RoundEndClassifier;
import marmot.domain.server.DesiredServer;
import marmot.domain.status.ServerStatus;
import marmot.files.directory.ServerDirectories;
import marmot.health.ContainerHealthCheck;
import marmot.health.RestartWindow;

public final class LiveProbes {
    private final ReadinessProbe readiness;
    private final HangProbe hang;
    private final DriftDetector drift;
    private final RestartWindow restarts;
    private final RoundEndClassifier rounds;
    private final StatusRepository statuses;
    private final RetryRule retry;
    private final Clock clock;

    public LiveProbes(
            ReadinessProbe readiness,
            HangProbe hang,
            DriftDetector drift,
            RestartWindow restarts,
            RoundEndClassifier rounds,
            StatusRepository statuses,
            RetryRule retry,
            Clock clock) {
        this.readiness = readiness;
        this.hang = hang;
        this.drift = drift;
        this.restarts = restarts;
        this.rounds = rounds;
        this.statuses = statuses;
        this.retry = retry;
        this.clock = clock;
    }

    public Probes of(Observation observation) {
        DesiredServer server = observation.server();
        ContainerSnapshot container = observation.container();
        return new Probes() {
            @Override
            public Optional<String> crashLoop() {
                int recent = restarts.recent(server.containerName(), container.restartCount());
                HealthStatus health = new ContainerHealthCheck(server.containerName(), recent).check();
                return health.healthy() ? Optional.empty() : Optional.of(health.detail());
            }

            @Override
            public boolean drifted() {
                return drift.drifted(server, container);
            }

            @Override
            public boolean answered() {
                return readiness.answered(server);
            }

            @Override
            public boolean hung() {
                return hang.hung(server);
            }

            @Override
            public Optional<RoundEnd> roundEnd() {
                if (!ServerDirectories.isDynamic(server.template())) {
                    return Optional.empty();
                }
                return rounds.classify(container.stoppedCleanly(), container.finishedAt());
            }

            @Override
            public RetryVerdict retry() {
                ServerStatus current = statuses.get(server.id());
                int attempts = current == null ? 0 : current.attempts();
                long failedAtMillis = current == null ? 0 : current.failedAtMillis();
                return retry.judge(attempts, failedAtMillis, clock.millis());
            }
        };
    }
}
