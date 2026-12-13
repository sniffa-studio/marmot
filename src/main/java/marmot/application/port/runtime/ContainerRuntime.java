package marmot.application.port.runtime;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import marmot.domain.container.ContainerSnapshot;
import marmot.domain.container.ContainerSpec;
import marmot.domain.container.ContainerStats;

public interface ContainerRuntime {
    Map<String, ContainerSnapshot> inspectAll(List<String> containerNames) throws IOException, InterruptedException;

    boolean isRunning(String containerName) throws IOException, InterruptedException;

    boolean exists(String containerName) throws IOException, InterruptedException;

    List<String> specContainers() throws IOException, InterruptedException;

    void run(ContainerSpec spec) throws IOException, InterruptedException;

    void ensureImage(String image) throws IOException, InterruptedException;

    void stopAndRemove(String containerName) throws IOException, InterruptedException;

    void pause(String containerName) throws IOException, InterruptedException;

    void unpause(String containerName) throws IOException, InterruptedException;

    String logs(String containerName, int tailLines) throws IOException, InterruptedException;

    ContainerStats stats(String containerName) throws IOException, InterruptedException;

    Map<String, ContainerStats> stats(List<String> containerNames) throws IOException, InterruptedException;
}
