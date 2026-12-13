package marmot.velocity;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

public record RegistrationPlan(Map<String, String> register, Set<String> unregister, Map<String, String> groups) {

    public static RegistrationPlan of(
            Map<String, String> ours,
            Set<String> fromProxyConfig,
            List<Discovered> discovered,
            Map<String, String> extraGroupNames,
            AddressMode mode) {
        Map<String, String> wanted = new LinkedHashMap<>();
        Map<String, String> groups = new TreeMap<>();
        Map<String, Discovered> firstOfGroup = new TreeMap<>();
        for (Discovered server : discovered) {
            if (server.proxy() || fromProxyConfig.contains(server.name())) {
                continue;
            }
            wanted.put(server.name(), server.addressFor(mode));
        }
        discovered.stream()
                .filter(server -> !server.proxy() && server.group() != null)
                .sorted(Comparator.comparing(Discovered::name))
                .forEach(server -> firstOfGroup.putIfAbsent(server.group(), server));
        Map<String, String> names = new TreeMap<>();
        firstOfGroup.keySet().forEach(group -> names.put(group, group));
        extraGroupNames.forEach((name, group) -> {
            if (firstOfGroup.containsKey(group)) {
                names.put(name, group);
            }
        });
        names.forEach((name, group) -> {
            if (wanted.containsKey(name) || fromProxyConfig.contains(name)) {
                return;
            }
            Discovered first = firstOfGroup.get(group);
            if (first == null) {
                return;
            }
            groups.put(name, group);
            wanted.put(name, first.addressFor(mode));
        });

        Map<String, String> register = new LinkedHashMap<>();
        wanted.forEach((name, address) -> {
            if (!address.equals(ours.get(name))) {
                register.put(name, address);
            }
        });
        Set<String> unregister = new LinkedHashSet<>();
        ours.forEach((name, address) -> {
            if (!wanted.containsKey(name) || !address.equals(wanted.get(name))) {
                unregister.add(name);
            }
        });
        return new RegistrationPlan(register, unregister, groups);
    }

    public boolean empty() {
        return register.isEmpty() && unregister.isEmpty();
    }
}
