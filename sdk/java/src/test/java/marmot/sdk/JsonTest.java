package marmot.sdk;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Map;
import marmot.sdk.internal.Json;
import marmot.sdk.model.CreateServer;
import marmot.sdk.model.Server;
import marmot.sdk.model.ServerStatus;
import marmot.sdk.model.State;
import org.junit.jupiter.api.Test;

class JsonTest {
    @Test
    void readsWhatItWrites() {
        Object value = Json.parse("{\"a\":[1,2.5,true,null,\"x\\n\\u00e9\"],\"b\":{}}");
        assertThat(Json.write(value)).isEqualTo("{\"a\":[1,2.5,true,null,\"x\\né\"],\"b\":{}}");
    }

    @Test
    void writesARequestWithoutTheFieldsLeftOut() {
        CreateServer server = CreateServer.builder()
                .name("lobby")
                .port(25566)
                .env(Map.of("MOTD", "hi"))
                .layers(List.of("base"))
                .state(State.STOPPED)
                .build();
        assertThat(Json.write(server.toJson()))
                .isEqualTo("{\"name\":\"lobby\",\"port\":25566,\"env\":{\"MOTD\":\"hi\"},"
                        + "\"state\":\"stopped\",\"layers\":[\"base\"]}");
    }

    @Test
    void readsAServerAndKeepsUnknownValuesReadable() {
        Server server = Server.fromJson(Json.parse("""
                {"name":"lobby","origin":"config","image":"i","type":"PAPER","version":"LATEST","port":1,
                 "rconPort":2,"memoryMb":0,"env":{},"desiredState":"running","status":"rebooting","proxy":false,
                 "exposed":false,"sleepAfterSeconds":0,"reportedAt":"2026-12-13T10:00:00Z","future":1}
                """));
        assertThat(server.status()).isEqualTo(ServerStatus.UNRECOGNIZED);
        assertThat(server.reportedAt()).hasToString("2026-12-13T10:00:00Z");
        assertThat(server.players()).isNull();
    }

    @Test
    void namesWhatIsMissing() {
        assertThatThrownBy(() -> Server.fromJson(Json.parse("{}")))
                .isInstanceOf(MarmotException.class)
                .hasMessageContaining("missing name");
        assertThatThrownBy(() -> Json.parse("{\"a\":"))
                .isInstanceOf(MarmotException.class)
                .hasMessageContaining("not valid JSON");
    }
}
