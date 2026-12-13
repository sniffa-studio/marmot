package marmot.adapter.docker.run;

import java.util.ArrayList;
import java.util.List;

public final class CommandRedaction {
    private CommandRedaction() {}

    public static List<String> redacted(String... command) {
        List<String> shown = new ArrayList<>(command.length);
        for (int i = 0; i < command.length; i++) {
            String argument = command[i];
            if (i > 0 && ("-e".equals(command[i - 1]) || "--env".equals(command[i - 1]))) {
                shown.add(hideValue(argument));
            } else if (argument.startsWith("--env=")) {
                shown.add("--env=" + hideValue(argument.substring("--env=".length())));
            } else {
                shown.add(argument);
            }
        }
        return shown;
    }

    private static String hideValue(String assignment) {
        int equals = assignment.indexOf('=');
        return equals < 0 ? assignment : assignment.substring(0, equals + 1) + "***";
    }
}
