package marmot.velocity;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;

final class Texts {
    private final MiniMessage mini = MiniMessage.miniMessage();
    private final Settings.Messages messages;

    Texts(Settings.Messages messages) {
        this.messages = messages;
    }

    Component starting(String server, long seconds) {
        return mini.deserialize(messages.starting(),
                Placeholder.unparsed("server", server), Placeholder.unparsed("seconds", String.valueOf(seconds)));
    }

    Component rejoin(String server) {
        return mini.deserialize(messages.rejoin(), Placeholder.unparsed("server", server));
    }

    Component gaveUp(String server) {
        return mini.deserialize(messages.gaveUp(), Placeholder.unparsed("server", server));
    }

    Component refused(String server) {
        return mini.deserialize(messages.refused(), Placeholder.unparsed("server", server));
    }

    Component full(String server) {
        return mini.deserialize(messages.full(), Placeholder.unparsed("server", server));
    }
}
