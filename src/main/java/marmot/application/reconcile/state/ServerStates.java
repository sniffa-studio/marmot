package marmot.application.reconcile.state;

import java.util.Collection;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.UnaryOperator;

public final class ServerStates {
    private final Map<String, ServerState> byContainer = new ConcurrentHashMap<>();

    public ServerState of(String containerName) {
        return byContainer.getOrDefault(containerName, ServerState.INITIAL);
    }

    public ServerState update(String containerName, UnaryOperator<ServerState> change) {
        return byContainer.compute(
                containerName, (name, current) -> change.apply(current == null ? ServerState.INITIAL : current));
    }

    public Set<String> retainOnly(Collection<String> containerNames) {
        Set<String> wanted = Set.copyOf(containerNames);
        Set<String> dropped = ConcurrentHashMap.newKeySet();
        byContainer.keySet().removeIf(name -> !wanted.contains(name) && dropped.add(name));
        return Set.copyOf(dropped);
    }

    public int size() {
        return byContainer.size();
    }
}
