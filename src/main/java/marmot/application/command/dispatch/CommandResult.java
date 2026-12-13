package marmot.application.command.dispatch;

import org.jspecify.annotations.Nullable;
import marmot.domain.status.ReportedStats;

public record CommandResult(
        boolean success, String result, @Nullable ReportedStats stats) {
    public static CommandResult ok(String result) {
        return new CommandResult(true, result, null);
    }

    public static CommandResult ok(ReportedStats stats) {
        return new CommandResult(true, "", stats);
    }

    public static CommandResult failed(String reason) {
        return new CommandResult(false, reason, null);
    }

    public static CommandResult failed(Exception error) {
        return failed(error.getMessage() == null ? error.toString() : error.getMessage());
    }
}
