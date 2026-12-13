package marmot.application.reconcile.state;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class ServerStatesTest {
    @Test
    void anUnknownServerStartsFromTheInitialState() {
        assertThat(new ServerStates().of("server-1")).isEqualTo(ServerState.INITIAL);
    }

    @Test
    void updatesAreKeptPerContainer() {
        ServerStates states = new ServerStates();

        states.update("server-1", state -> state.withReadiness(Readiness.ANSWERED));

        assertThat(states.of("server-1").answered()).isTrue();
        assertThat(states.of("server-2").answered()).isFalse();
    }

    @Test
    void retainOnlyDropsServersThatDisappeared() {
        ServerStates states = new ServerStates();
        states.update("server-1", state -> state.withGaveUp(true));
        states.update("server-2", state -> state.withPreparation(Preparation.PREPARED));

        assertThat(states.retainOnly(List.of("server-2"))).containsExactly("server-1");

        assertThat(states.size()).isEqualTo(1);
        assertThat(states.of("server-1")).isEqualTo(ServerState.INITIAL);
        assertThat(states.of("server-2").prepared()).isTrue();
    }

    @Test
    void witherChangesOnlyItsOwnField() {
        ServerState state = ServerState.INITIAL
                .withReadiness(Readiness.ANSWERED)
                .withConfirmedAbsent(true)
                .withUnlabelled(true);

        ServerState next = state.withGaveUp(true);

        assertThat(next.answered()).isTrue();
        assertThat(next.confirmedAbsent()).isTrue();
        assertThat(next.unlabelled()).isTrue();
        assertThat(next.gaveUp()).isTrue();
        assertThat(next.prepared()).isFalse();
        assertThat(next.lastReport()).isNull();
    }
}
