package marmot.velocity;

import com.google.inject.Inject;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.proxy.ProxyInitializeEvent;
import com.velocitypowered.api.plugin.annotation.DataDirectory;
import com.velocitypowered.api.proxy.ProxyServer;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;

public final class MarmotVelocity {
    private final ProxyServer proxy;
    private final Logger logger;
    private final Path folder;
    private final AtomicBoolean unreachable = new AtomicBoolean();

    @Inject
    public MarmotVelocity(ProxyServer proxy, Logger logger, @DataDirectory Path folder) {
        this.proxy = proxy;
        this.logger = logger;
        this.folder = folder;
    }

    @Subscribe
    public void onInitialize(ProxyInitializeEvent event) throws IOException {
        Settings settings = Settings.load(folder, System::getenv);
        if (settings.token() == null) {
            logger.warn("no token for marmot, set marmot.token-file in {} or MARMOT_TOKEN", folder.resolve(Settings.FILE));
        }
        Clock clock = Clock.systemUTC();
        MarmotClient client = new MarmotClient(settings.url(), settings.token());
        Directory directory = new Directory(proxy, logger, settings, clock);
        Texts texts = new Texts(settings.messages());
        Executor async = task -> proxy.getScheduler().buildTask(this, task).schedule();
        Holds holds = new Holds(proxy, logger, settings, directory, texts, clock);
        Waker waker = new Waker(client, directory, async, logger, texts);

        proxy.getEventManager().register(this, new Routing(proxy, logger, settings, directory, holds, waker, texts));
        proxy.getCommandManager().register(
                proxy.getCommandManager().metaBuilder("marmot").plugin(this).build(),
                new MarmotCommand(directory, client, async));
        proxy.getScheduler().buildTask(this, () -> poll(client, directory))
                .repeat(settings.pollInterval().toMillis(), TimeUnit.MILLISECONDS)
                .schedule();
        proxy.getScheduler().buildTask(this, holds::tick)
                .delay(1, TimeUnit.SECONDS)
                .repeat(Duration.ofSeconds(1).toMillis(), TimeUnit.MILLISECONDS)
                .schedule();
        logger.info("asking marmot at {} for servers every {}s", settings.url(), settings.pollInterval().toSeconds());
    }

    private void poll(MarmotClient client, Directory directory) {
        try {
            directory.update(client.discovery());
            if (unreachable.getAndSet(false)) {
                logger.info("marmot answers again");
            }
        } catch (IOException | RuntimeException e) {
            if (!unreachable.getAndSet(true)) {
                logger.warn("could not ask marmot for servers, keeping the last list: {}", e.getMessage());
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
