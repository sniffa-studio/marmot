package marmot.velocity;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class MarmotClientTest {
    @Test
    void readsTheDiscoveryAnswer() {
        List<Discovered> servers = MarmotClient.parseDiscovery("""
                {"node":"node-1","servers":[
                  {"name":"lobby","state":"running","ready":true,"proxy":false,"players":3,"maxPlayers":20,
                   "address":"lobby:25565","hostAddress":"127.0.0.1:25566"},
                  {"name":"game-1","group":"game","state":"asleep","ready":false,"proxy":false,"players":0,
                   "maxPlayers":0,"address":"game-1:25565","hostAddress":"127.0.0.1:25567","extra":1}
                ]}
                """);

        assertThat(servers).hasSize(2);
        assertThat(servers.get(0).group()).isNull();
        assertThat(servers.get(0).ready()).isTrue();
        assertThat(servers.get(1).group()).isEqualTo("game");
        assertThat(servers.get(1).needsWake()).isTrue();
        assertThat(servers.get(1).addressFor(AddressMode.HOST)).isEqualTo("127.0.0.1:25567");
    }

    @Test
    void anAnswerWithoutServersIsEmpty() {
        assertThat(MarmotClient.parseDiscovery("{}")).isEmpty();
    }
}
