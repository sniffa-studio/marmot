import java.time.Duration;
import marmot.sdk.Marmot;
import marmot.sdk.MarmotException;
import marmot.sdk.ServerHandle;
import marmot.sdk.model.CreateServer;

public class Example {
    public static void main(String[] args) {
        String url = env("MARMOT_URL", "http://127.0.0.1:8742");
        String name = env("MARMOT_SERVER", "example-1");
        Marmot marmot = Marmot.connect(url, System.getenv("MARMOT_TOKEN"));

        try {
            marmot.servers().create(CreateServer.builder()
                    .name(name)
                    .port(Integer.parseInt(env("MARMOT_PORT", "25600")))
                    .template(env("MARMOT_TEMPLATE", "minigame"))
                    .build());
            System.out.println("created " + name);
        } catch (MarmotException.Conflict e) {
            marmot.server(name).start();
            System.out.println(name + " exists already, starting it");
        }

        ServerHandle server = marmot.server(name);
        server.awaitRunning(Duration.ofMinutes(3));
        System.out.println(name + " is running");
        System.out.println("list: " + server.command("list").output());
        server.sleep();
        System.out.println(name + " is asleep, wake it with POST /v1/wake or a join through the proxy");
    }

    private static String env(String name, String fallback) {
        String value = System.getenv(name);
        return value == null || value.isBlank() ? fallback : value;
    }
}
