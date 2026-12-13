package marmot.application.reconcile.observe;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import marmot.application.reconcile.state.ServerStates;
import marmot.domain.container.ContainerSnapshot;
import marmot.domain.server.DesiredServer;
import marmot.fake.FakeContainerRuntime;
import marmot.testdata.DesiredServers;

class ObserverTest {
    private final FakeContainerRuntime docker = new FakeContainerRuntime();
    private final ServerStates states = new ServerStates();
    private final Observer observer = new Observer(docker, states);

    @Test
    void trustsDockerPsWhenInspectMissesALiveContainer() throws Exception {
        docker.existing.add("server-1");
        docker.running.add("server-1");
        DesiredServer server =
                DesiredServers.aServer().containerName("server-1").build();

        Observation observation = observer.observe(server, ContainerSnapshot.MISSING);

        assertThat(observation.container().exists()).isTrue();
        assertThat(observation.container().running()).isTrue();
    }

    @Test
    void aStoppedServerConfirmedAbsentIsNotAskedAgain() throws Exception {
        DesiredServer server = DesiredServers.aServer()
                .containerName("server-1")
                .desiredState(DesiredServer.DesiredState.STOPPED)
                .build();
        observer.observe(server, ContainerSnapshot.MISSING);
        assertThat(states.of("server-1").confirmedAbsent()).isTrue();

        docker.existing.add("server-1");

        assertThat(observer.observe(server, ContainerSnapshot.MISSING)
                        .container()
                        .exists())
                .isFalse();
    }

    @Test
    void aRunningServerIsAlwaysCheckedAgain() throws Exception {
        DesiredServer server =
                DesiredServers.aServer().containerName("server-1").build();
        observer.observe(server, ContainerSnapshot.MISSING);

        assertThat(states.of("server-1").confirmedAbsent()).isFalse();
    }
}
