# Marmot

Run Minecraft servers in Docker from a YAML file or a REST API. Servers sleep when nobody needs
them and wake when a player wants to join.

Status: early. Its core runs a real network every day, but the configuration and the API may
still change before 1.0.

## What it does

- Keeps the containers on one machine in line with what you wrote down: starts what is missing,
  stops what should be stopped, recreates what changed and removes what you deleted.
- Restarts a crashed server, gives up on one that crash-loops, restarts one that hangs.
- Runs minigame rounds from a template folder: every round starts from a fresh copy.
- A REST API with a bearer token to create, start, stop, restart and delete servers, run console
  commands and read the log. An OpenAPI 3.1 document describes it.
- Servers go to sleep after they were empty for a while (`sleep-after`) and wake when a player
  wants to join.
- A Velocity plugin, `marmot-velocity`, registers Marmot's servers on the proxy by itself, wakes a
  sleeping server when a player heads for it, keeps the player where they are with a countdown and
  sends them over once it is up. Servers made from one template form a group: `/server bedwars`
  picks the emptiest one.

Servers run on the images [itzg/minecraft-server](https://github.com/itzg/docker-minecraft-server)
and [itzg/mc-proxy](https://github.com/itzg/docker-mc-proxy).

## Quick start

```sh
sudo install -d -o 1000 -g 1000 /var/lib/marmot
sudo install -d /etc/marmot
openssl rand -hex 32 | sudo install -m 600 -o 1000 -g 1000 /dev/stdin /etc/marmot/token
sudo cp marmot.example.yml /etc/marmot/marmot.yml

docker run -d --name marmot --restart unless-stopped \
  --group-add "$(getent group docker | cut -d: -f3)" \
  -v /var/run/docker.sock:/var/run/docker.sock \
  -v /var/lib/marmot:/var/lib/marmot \
  -v /etc/marmot:/etc/marmot:ro \
  -e MARMOT_API_TOKEN_FILE=/etc/marmot/token \
  -p 127.0.0.1:8742:8742 \
  ghcr.io/sniffa-studio/marmot:latest
```

The image runs on amd64 and arm64. `docker build -t marmot .` builds it from source instead.

Marmot runs as user 1000, the same user the server images use. The data directory has to be
mounted at the same path inside and outside the container, because Marmot hands those paths to
Docker for the servers it starts. Inside a container Marmot joins its Docker network and reaches
the servers by name.

Create a server:

```sh
curl -H "Authorization: Bearer $(sudo cat /etc/marmot/token)" \
  -d '{"name":"survival","port":25570,"version":"1.21.11","memoryMb":4096}' \
  http://127.0.0.1:8742/v1/servers
```

## With Velocity

Let Marmot run the proxy as well, so it hands the proxy's forwarding secret to every server
behind it:

```yaml
servers:
  proxy:
    type: VELOCITY
    port: 25565
  lobby:
    version: 1.21.11
    port: 25566
templates:
  bedwars:
    version: 1.21.11
    sleep-after: 5m
```

Then put `marmot-velocity.jar` (from the [releases](https://github.com/sniffa-studio/marmot/releases),
or built by `./gradlew :velocity:jar` into `velocity/build/libs`) into `/var/lib/marmot/servers/proxy/plugins/` and, in `plugins/marmot-velocity/config.yml`
next to it:

```yaml
marmot:
  url: http://marmot:8742
  token-file: token        # a copy of /etc/marmot/token in this folder
hold-on: lobby
```

Servers you add to `marmot.yml` or through the API show up on the proxy within seconds, without
touching `velocity.toml`. The plugin works on any Velocity 3.4 or newer.

## SDKs

Clients for Java, TypeScript and Go, generated from the OpenAPI document with a small hand-written
layer on top. None of them pulls in a dependency.

```java
Marmot marmot = Marmot.connect("http://127.0.0.1:8742", token);
marmot.servers().create(CreateServer.builder().name("bedwars-1").port(25600).template("bedwars").build());
marmot.server("bedwars-1").awaitRunning(Duration.ofMinutes(3));
marmot.server("bedwars-1").command("list");
```

```ts
const marmot = Marmot.connect("http://127.0.0.1:8742", token);
await marmot.server("bedwars-1").wake();
```

```go
client := marmot.New("http://127.0.0.1:8742", token)
result, err := client.Server("bedwars-1").Command(ctx, "list")
```

More in [docs/sdk.md](docs/sdk.md), runnable scripts in [examples/](examples).

Everything else, the configuration reference and the API, is in [docs/README.md](docs/README.md).

## Building

Java 25. `./gradlew build` runs the tests, `./gradlew installDist` puts a runnable copy in
`build/install/marmot`, `./gradlew :velocity:jar` builds the plugin. The SDKs are built and tested
as described in [docs/sdk.md](docs/sdk.md#working-on-the-sdks).

`tools/e2e/run.sh` runs the whole thing for real: Marmot in Docker with a Velocity proxy, a lobby,
a group of two sleeping game servers and a sleeping server of its own, and three bots. One asks for
the group and is held until a member is up, one lands on the emptier member after `/marmot wake`
on the proxy console, and one logs in straight to the sleeping server and waits on the lobby until
it is up. Afterwards everything falls asleep again.

## License

MIT
