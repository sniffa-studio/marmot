package marmot.velocity;

import static marmot.velocity.Servers.server;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class RegistrationPlanTest {
    private final Discovered lobby = server("lobby", null, "running", 2, 20);
    private final Discovered game1 = server("game-1", "game", "asleep", 0, 0);
    private final Discovered game2 = server("game-2", "game", "running", 1, 20);
    private final Discovered proxy =
            new Discovered("proxy", null, "running", true, true, 3, 500, "proxy:25577", "127.0.0.1:25565");

    @Test
    void registersNewServersAndAGroupButNeverTheProxy() {
        RegistrationPlan plan = RegistrationPlan.of(
                Map.of(), Set.of(), List.of(lobby, game1, game2, proxy), Map.of(), AddressMode.NETWORK);

        assertThat(plan.register()).containsOnlyKeys("lobby", "game-1", "game-2", "game");
        assertThat(plan.register().get("game-1")).isEqualTo("game-1:25565");
        assertThat(plan.register().get("game")).isEqualTo("game-1:25565");
        assertThat(plan.groups()).containsExactly(Map.entry("game", "game"));
        assertThat(plan.unregister()).isEmpty();
    }

    @Test
    void serversFromTheProxyConfigAreNeverTouched() {
        RegistrationPlan plan = RegistrationPlan.of(
                Map.of(), Set.of("lobby", "game"), List.of(lobby, game1), Map.of(), AddressMode.NETWORK);

        assertThat(plan.register()).containsOnlyKeys("game-1");
        assertThat(plan.groups()).isEmpty();
    }

    @Test
    void dropsOnlyWhatItRegisteredItselfAndMovesChangedAddresses() {
        RegistrationPlan plan = RegistrationPlan.of(
                Map.of("lobby", "lobby:25565", "old", "old:25565", "game-2", "127.0.0.1:1"),
                Set.of("hub"),
                List.of(lobby, game2),
                Map.of(),
                AddressMode.NETWORK);

        assertThat(plan.unregister()).containsExactlyInAnyOrder("old", "game-2");
        assertThat(plan.register()).containsOnlyKeys("game-2", "game");
        assertThat(plan.register().get("game-2")).isEqualTo("game-2:25565");
    }

    @Test
    void nothingChangesWhenEverythingIsInPlace() {
        RegistrationPlan plan = RegistrationPlan.of(
                Map.of("lobby", "lobby:25565"), Set.of(), List.of(lobby), Map.of(), AddressMode.NETWORK);

        assertThat(plan.empty()).isTrue();
    }

    @Test
    void hostAddressesAndExtraGroupNames() {
        RegistrationPlan plan = RegistrationPlan.of(
                Map.of(), Set.of(), List.of(game1), Map.of("minigames", "game", "nope", "missing"), AddressMode.HOST);

        assertThat(plan.register().get("game-1")).startsWith("127.0.0.1:");
        assertThat(plan.groups()).containsOnlyKeys("game", "minigames");
    }

    @Test
    void aServerNamedLikeItsGroupWins() {
        Discovered named = server("game", "game", "running", 0, 20);

        RegistrationPlan plan =
                RegistrationPlan.of(Map.of(), Set.of(), List.of(named, game1), Map.of(), AddressMode.NETWORK);

        assertThat(plan.groups()).isEmpty();
        assertThat(plan.register().get("game")).isEqualTo("game:25565");
    }
}
