package marmot.application.command.dispatch;

import java.io.IOException;
import java.time.Duration;
import java.util.function.Predicate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import marmot.common.resilience.Backoff;
import marmot.common.resilience.Retry;
import marmot.application.port.backend.CommandSource;

public final class CommandCompletion {
    private static final Logger LOGGER = LoggerFactory.getLogger(CommandCompletion.class);
    private static final int ATTEMPTS = 3;

    private final CommandSource source;
    private final RecentCommands recent;
    private final Duration retryDelay;
    private final Predicate<Exception> absorbed;

    public CommandCompletion(
            CommandSource source, RecentCommands recent, Duration retryDelay, Predicate<Exception> absorbed) {
        this.source = source;
        this.recent = recent;
        this.retryDelay = retryDelay;
        this.absorbed = absorbed;
    }

    public void complete(String commandId, CommandResult outcome) {
        Retry retry = Retry.builder()
                .attempts(ATTEMPTS)
                .backoff(Backoff.fixed(retryDelay))
                .retryOn(IOException.class)
                .onRetry((attempt, failure, wait) -> failed(commandId, attempt, failure))
                .build();
        try {
            retry.run(() -> source.completeCommand(commandId, outcome.success(), outcome.result(), outcome.stats()));
            recent.reported(commandId);
            return;
        } catch (IOException e) {
            failed(commandId, ATTEMPTS, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        recent.notReported(commandId, outcome);
    }

    private void failed(String commandId, int attempt, Exception failure) {
        if (!absorbed.test(failure)) {
            LOGGER.warn("completeCommand failed for {} (attempt {})", commandId, attempt, failure);
        }
    }
}
