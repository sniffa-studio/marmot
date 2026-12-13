package marmot.velocity;

import static marmot.velocity.Servers.server;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class GroupChoiceTest {
    @Test
    void picksTheReadyMemberWithTheFewestPlayers() {
        List<Discovered> servers = List.of(
                server("game-1", "game", "running", 5, 20),
                server("game-2", "game", "running", 2, 20),
                server("game-3", "game", "asleep", 0, 0));

        Optional<GroupChoice> choice = GroupChoice.pick("game", servers, Map.of("game-2", 9), name -> true);

        assertThat(choice).contains(new GroupChoice(GroupChoice.Kind.CONNECT, "game-1"));
    }

    @Test
    void skipsFullMembers() {
        List<Discovered> servers = List.of(
                server("game-1", "game", "running", 20, 20),
                server("game-2", "game", "asleep", 0, 0));

        Optional<GroupChoice> choice = GroupChoice.pick("game", servers, Map.of(), name -> name.equals("game-1"));

        assertThat(choice).contains(new GroupChoice(GroupChoice.Kind.WAKE, "game-2"));
    }

    @Test
    void waitsForAStartingMemberBeforeWakingAnother() {
        List<Discovered> servers = List.of(
                server("game-1", "game", "asleep", 0, 0),
                server("game-2", "game", "starting", 0, 0));

        Optional<GroupChoice> choice = GroupChoice.pick("game", servers, Map.of(), name -> false);

        assertThat(choice).contains(new GroupChoice(GroupChoice.Kind.WAIT, "game-2"));
    }

    @Test
    void nothingWhenEveryMemberFailedOrTheGroupIsUnknown() {
        List<Discovered> servers = List.of(server("game-1", "game", "failed", 0, 0));

        assertThat(GroupChoice.pick("game", servers, Map.of(), name -> false)).isEmpty();
        assertThat(GroupChoice.pick("other", servers, Map.of(), name -> true)).isEmpty();
    }
}
