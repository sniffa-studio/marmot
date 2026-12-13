package marmot.velocity;

import com.velocitypowered.api.proxy.Player;
import java.io.IOException;
import java.util.concurrent.Executor;
import org.slf4j.Logger;

final class Waker {
    private final MarmotClient client;
    private final Directory directory;
    private final Executor async;
    private final Logger logger;
    private final Texts texts;

    Waker(MarmotClient client, Directory directory, Executor async, Logger logger, Texts texts) {
        this.client = client;
        this.directory = directory;
        this.async = async;
        this.logger = logger;
        this.texts = texts;
    }

    void wakeIfAsleep(Player player, String server) {
        boolean asleep = directory.find(server).map(Discovered::needsWake).orElse(false);
        if (!asleep) {
            return;
        }
        async.execute(() -> {
            try {
                MarmotClient.WakeAnswer answer = client.wake(server, player.getUsername(), player.getUniqueId());
                logger.info("woke {} for {}: {}", server, player.getUsername(), answer);
                if (answer == MarmotClient.WakeAnswer.REFUSED || answer == MarmotClient.WakeAnswer.UNKNOWN_SERVER) {
                    player.sendMessage(texts.refused(server));
                }
            } catch (IOException e) {
                logger.warn("could not reach marmot to wake {}: {}", server, e.getMessage());
                player.sendMessage(texts.refused(server));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
    }
}
