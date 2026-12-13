package marmot.domain.server;

import static org.assertj.core.api.Assertions.assertThat;

import marmot.testdata.DesiredServers;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class ReachTest {
    private final DesiredServer lobby =
            DesiredServers.aServer().containerName("lobby").port(25566).rconPort(35566).build();
    private final DesiredServer proxy =
            DesiredServers.aServer().containerName("proxy").port(25565).proxy(true).build();

    @AfterEach
    void backToTheHost() {
        Reach.throughNetwork(false);
    }

    @Test
    void onTheHostServersAreReachedOnTheirPublishedLoopbackPorts() {
        assertThat(Reach.host(lobby)).isEqualTo("127.0.0.1");
        assertThat(Reach.gamePort(lobby)).isEqualTo(25566);
        assertThat(Reach.rconPort(lobby)).isEqualTo(35566);
    }

    @Test
    void inAContainerServersAreReachedByNameOnTheirOwnPorts() {
        Reach.throughNetwork(true);

        assertThat(Reach.host(lobby)).isEqualTo("lobby");
        assertThat(Reach.gamePort(lobby)).isEqualTo(25565);
        assertThat(Reach.rconPort(lobby)).isEqualTo(25575);
        assertThat(Reach.gamePort(proxy)).isEqualTo(25577);
    }
}
