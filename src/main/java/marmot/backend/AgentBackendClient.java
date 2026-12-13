package marmot.backend;

import marmot.application.port.backend.CommandSource;
import marmot.application.port.backend.ConsolePublisher;
import marmot.application.port.backend.DesiredStateSource;
import marmot.application.port.backend.StatsPublisher;
import marmot.application.port.backend.StatusPublisher;

public interface AgentBackendClient
        extends DesiredStateSource, StatusPublisher, CommandSource, ConsolePublisher, StatsPublisher {}
