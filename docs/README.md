# Marmot

Marmot keeps the Minecraft servers on one machine running the way you described them. You
describe them in `marmot.yml`, through the REST API, or both. Marmot compares that with what
Docker actually has every few seconds and closes the gap: it starts what is missing, stops what
should be stopped, recreates what changed and removes what you deleted. It recovers by itself
after a reboot, because nothing it does is a one-off order.

## Contents

- [Running it](#running-it)
- [marmot.yml](#marmotyml)
- [Servers](#servers)
- [Templates and rounds](#templates-and-rounds)
- [Behind a proxy or exposed](#behind-a-proxy-or-exposed)
- [The API](#the-api) and the [SDKs](sdk.md)
- [Waking servers](#waking-servers)
- [Sleeping when empty](#sleeping-when-empty)
- [Discovery](#discovery)
- [The Velocity plugin](#the-velocity-plugin)
- [How it keeps servers running](#how-it-keeps-servers-running)
- [Files on disk](#files-on-disk)
- [Metrics](#metrics)
- [What Marmot touches](#what-marmot-touches)

## Running it

Marmot needs Docker and access to its socket. It runs either as a container (see the
[README](../README.md)) or straight on the host:

```sh
./gradlew installDist
sudo MARMOT_CONFIG=/etc/marmot/marmot.yml build/install/marmot/bin/marmot
```

As a container it runs as user 1000, the user the server images use, and reaches the servers by
name on its Docker network. On the host it reaches them on the loopback ports it publishes.
`reach` in `marmot.yml` (or `MARMOT_REACH`) overrides the guess: `auto` (the default), `host` or
`network`.

[`deploy/compose.yml`](../deploy/compose.yml) runs it with Docker Compose
(`DOCKER_GID=$(getent group docker | cut -d: -f3) docker compose -f deploy/compose.yml up -d`),
[`deploy/marmot.service`](../deploy/marmot.service) runs `build/install/marmot` copied to
`/opt/marmot` as a systemd service on the host.

`marmot health` asks the running Marmot on this machine for `/healthz` and exits 0 when it
answers. The image uses it as its health check.

## marmot.yml

Marmot reads `/etc/marmot/marmot.yml`, or the file `MARMOT_CONFIG` names. Without the default
file it starts with no servers and only the API. Keys are checked: a typo is an error, not a
silently ignored line.

```yaml
node: node-1                 # name of this machine
data-dir: /var/lib/marmot    # everything Marmot keeps, see "Files on disk"
network: marmot              # Docker network the servers join, created if missing
sync-interval-seconds: 15    # how often the full comparison runs
reach: auto                  # auto, host or network
prune-images: false          # true runs "docker image prune" once a day

api:
  listen: 127.0.0.1:8742
  token-file: /etc/marmot/token

limits:
  template-cpus: 2           # CPUs a round may use, 0 is no limit
  static-cpus: 4             # CPUs any other server may use
  default-memory-mb: 2048    # memory of a Paper server that sets none, 0 is no limit
  pids: 4096                 # processes and threads per container, 0 is no limit

link-template-jars: true     # hard link jars into rounds instead of copying them

image-pins:                  # tag used when an image is named without one, or "off"
  itzg/minecraft-server: 2026.10.0-java25
  itzg/mc-proxy: 2026.10.1-java25

operators:                   # passed to every static server as OPS
  - name: Notch
    uuid: 069a79f4-44e9-4726-a5be-fca90e38aaf5

sleep-after: "off"           # default for every server, see "Sleeping when empty"
templates: {}                # see "Templates and rounds"
servers: {}                  # see "Servers"
```

Environment variables win over the file: `MARMOT_NODE`, `MARMOT_DATA_DIR`, `MARMOT_NETWORK`,
`MARMOT_REACH`, `MARMOT_API_LISTEN`, `MARMOT_API_TOKEN_FILE`, and `MARMOT_API_TOKEN` for the token
itself.

Marmot looks at the file every two seconds. Changes to `servers` and `templates` apply right away.
A file that is no longer valid is reported in the log and the last good version stays in use.
`data-dir`, `network` and `api` apply after a restart of Marmot.

## Servers

```yaml
servers:
  lobby:
    port: 25566              # required, the port on this machine
    image: itzg/minecraft-server
    type: PAPER              # anything itzg/minecraft-server understands; VELOCITY, BUNGEECORD
                             # and WATERFALL make it a proxy on itzg/mc-proxy
    version: 1.21.11         # default LATEST
    memory-mb: 3072
    env:                     # extra environment, wins over Marmot's own defaults
      MOTD: Welcome
    state: running           # or stopped, or asleep (stopped until a player wants to join)
    sleep-after: 10m         # stop it after it was empty this long, see "Sleeping when empty"
    rcon: true               # default true
    rcon-port: 35566         # default port + 10000
    exposed: false           # see "Behind a proxy or exposed"
    layers: [paper-base]     # folders under templates/ laid over the server on every start
    template: minigame       # makes it a round server, see below
```

Names are lower case letters, digits, `-`, `_` and `.`. A name is also the container name and the
folder name. Two servers cannot share a port, and a game port cannot take another server's RCON
port.

Marmot sets a few defaults for Paper and similar servers: `EULA=TRUE`, a G1 tuned JVM, view and
simulation distance 6, and the heap from `memory-mb` with a quarter (at least 1 GB) left for the
rest of the JVM. `env` overrides any of them.

The RCON password is derived from a random secret Marmot creates once in
`<data-dir>/state/secret`, so it is stable per server and differs between servers.

## Templates and rounds

A server with a `template` runs rounds. Every round starts from a fresh copy of
`<data-dir>/templates/<template>`: first the template's `layers` in order, then the template
folder itself, then the chosen map. When a round's server stops with exit code 0 the next round
starts within a couple of seconds.

```yaml
templates:
  bedwars:
    version: 1.21.11
    memory-mb: 3072
    env: {MODE: solo}
    layers: [paper-base]        # folders under templates/, copied first
    artifacts: [bedwars-plugin] # folders under artifacts/ whose newest plugin jar goes into plugins/
    maps: [castle, forest]      # folders under templates/, one is copied in last
    map-mode: balanced          # balanced picks the map the fewest rounds play right now,
                                # anything else picks at random
servers:
  bedwars-1:
    template: bedwars
    port: 25567
    env: {MODE: duos}           # merged over the template's env
```

A round of a Paper template does not download Paper itself. Marmot keeps the latest build of each
version in `<data-dir>/cache/paper`, checks PaperMC for a newer one at most once an hour and hands
the jar to the container read-only. When PaperMC cannot be reached the newest cached build is used.
When `paper-<version>-<build>.aot` lies next to the jar, a round starts with `-XX:AOTCache` on it.

Rounds get half the default CPU shares, so a busy machine gives its CPU to the other servers
first. Jars are hard linked from the template rather than copied (`link-template-jars`), everything
else is copied, so a round can never change its template. Before copying, Marmot checks there is
enough free disk.

## Behind a proxy or exposed

By default a server sits behind a proxy: it publishes its port on `127.0.0.1` only and runs in
offline mode with `ENFORCE_SECURE_PROFILE=FALSE`, because the proxy does the login. When a proxy
server is part of the same `marmot.yml`, Marmot copies the proxy's `forwarding.secret` into every
backend's `config/paper-global.yml` and turns on Velocity modern forwarding, so players arrive with
their real name and skin.

A proxy publishes its port on every interface, for UDP as well (voice chat plugins that share the
proxy's port).

`exposed: true` is for a server players join directly: it listens on every interface and runs in
online mode.

## The API

Marmot answers on `api.listen` (default `127.0.0.1:8742`). Every route except `/healthz` and
`/v1/openapi.json` needs `Authorization: Bearer <token>`. Marmot refuses to listen anywhere but
loopback without a token. The full description is [`api/openapi.yaml`](../api/openapi.yaml), also
served at `/v1/openapi.json`.

| Route | What it does |
|---|---|
| `GET /healthz` | `ok` while Marmot runs |
| `GET /v1/openapi.json` | the OpenAPI document |
| `GET /metrics` | Prometheus metrics |
| `GET /v1/node` | node name, network, server count, templates, disk, memory and CPU of the machine |
| `GET /v1/servers` | every server with its desired state, status, players, CPU and memory |
| `POST /v1/servers` | create a server, same fields as in `marmot.yml` in camelCase plus `name` |
| `GET /v1/servers/{name}` | one server |
| `PATCH /v1/servers/{name}` | change `state`, `memoryMb`, `env` or `sleepAfter` |
| `DELETE /v1/servers/{name}` | delete a server created through the API; its files stay |
| `POST /v1/servers/{name}/restart` | stop the server, Marmot starts it again |
| `POST /v1/servers/{name}/command` | run `{"command": "..."}` over RCON and return the answer |
| `GET /v1/servers/{name}/console?lines=200` | the last log lines |
| `POST /v1/wake` | start a stopped server, see below |
| `GET /v1/discovery` | every server with its state, players and address for a proxy, see below |

`status` is what Marmot has seen since the last change of the desired state: `starting` until a
server that should run answers, then `running`; `stopping` until a server that should not run is
gone, then `stopped`; `failed` when it gave up. Right after a start, wake or sleep the status
never repeats what was seen before that change, so waiting for `running` is safe.

Errors come back as `{"error": "..."}` with 400 (invalid), 401 (token), 404 (unknown server),
409 (clashes with the current state, for example a taken port or deleting a server from the file)
or 504 (the server did not answer in time).

Servers created through the API are stored in `<data-dir>/state/servers.json`. A `PATCH` of a
server from `marmot.yml` is stored there as well and kept until the server leaves the file; the
file itself is never rewritten. A server can only be deleted where it was defined.

Clients for Java, TypeScript and Go are in [`sdk/`](../sdk), see [sdk.md](sdk.md).

## Waking servers

`POST /v1/wake` with `{"server": "survival", "player": "Notch", "uuid": "..."}` sets a stopped
server to running and answers 202. A server that is already meant to run answers 200, an unknown
one 404. Any 2xx answer means the server is starting or running, so a proxy plugin can hold the
player until the server answers and then send them over.

Stopping a server again is a `PATCH` with `{"state": "stopped"}`.

## Sleeping when empty

`sleep-after` stops a server once nobody has played on it for that long. It takes `45s`, `10m`,
`1h30m` or `off`, and can be set on a server, on a template (for every server made from it) and at
the top of `marmot.yml` as the default for all of them, in that order of precedence. It is off
unless set. Proxies never sleep.

```yaml
sleep-after: 30m
templates:
  bedwars:
    sleep-after: 5m
servers:
  lobby:
    port: 25566
    sleep-after: "off"
```

Players are counted over RCON every 15 seconds. The clock starts at the first count of zero
after the server came up, so a server that was just started or woken always gets the full time,
and a count that cannot be read (RCON off or not answering) neither starts nor resets it. A
server that falls asleep is stopped and its state becomes `asleep`. That state is kept across
restarts of Marmot, shown as `desiredState` in the API and as `state` in the discovery, and
`POST /v1/wake` or a `PATCH` to `running` starts it again. `state: asleep` in `marmot.yml` starts a
server asleep.

## Discovery

`GET /v1/discovery` lists every server the way a proxy needs it:

```json
{"node": "node-1", "servers": [
  {"name": "lobby", "state": "running", "ready": true, "proxy": false, "players": 3, "maxPlayers": 20,
   "address": "lobby:25565", "hostAddress": "127.0.0.1:25566"},
  {"name": "bedwars-1", "group": "bedwars", "state": "asleep", "ready": false, "proxy": false,
   "players": 0, "maxPlayers": 0, "address": "bedwars-1:25565", "hostAddress": "127.0.0.1:25567"}
]}
```

`state` is `running`, `starting`, `stopped`, `asleep` or `failed`, and `ready` is true once the
server answers status pings. `group` is the template a server is made from; servers of one template
can stand in for each other. `address` works from a container on Marmot's network (a proxy that
Marmot runs itself), `hostAddress` from the machine Marmot runs on.

## The Velocity plugin

`marmot-velocity` is a plugin for Velocity 3.4 or newer. It asks Marmot for `GET /v1/discovery`
every few seconds and keeps the proxy in line with it.

```yaml
marmot:
  url: http://marmot:8742   # MARMOT_URL wins
  token-file: token         # relative to the plugin folder; MARMOT_TOKEN wins, or token: "..."
poll-interval: 5s
address: network            # network: marmot-name:25565, host: 127.0.0.1:<port>
hold-on: lobby              # where a fresh login waits while its server starts
wake-timeout: 3m
groups:                     # extra names for groups, name: template
  minigames: bedwars
messages:                   # MiniMessage, with <server> and <seconds>
  starting: "<gray><server> is starting, you will be moved over <dark_gray>(<seconds>s)"
  rejoin: "<yellow><server> is starting. Join again in a moment."
  gave-up: "<red><server> did not start in time."
  refused: "<red><server> could not be started."
  full: "<red>Every <server> server is busy right now."
```

The file is written with these defaults on the first start.

**Registering.** Every server Marmot reports, except proxies, is registered under its own name.
Servers in `velocity.toml` are never touched, and a server Marmot reports with the name of one of
them is left out. When Marmot drops a server, the plugin unregisters it, but only servers it
registered itself. With `address: network` the proxy reaches servers by container name, which
works when Marmot runs the proxy; with `host` it uses `127.0.0.1:<port>`, for a proxy running on
the same machine outside Docker.

**Groups.** Servers made from the same template form a group named like the template, and the
plugin registers a server under that name too (unless a real server has it). Connecting to the
group, through `/server bedwars`, a `try` entry or a forced host, picks the member that is up and
has the fewest players. If none is up, it waits for one that is starting, or wakes a sleeping one.
`groups` adds further names for a group.

**Waking and holding.** When a player heads for a server that is asleep or stopped, the plugin
calls `POST /v1/wake`, keeps the player where they are and shows the countdown from `starting` in
the action bar. It pings the server every few seconds and sends the player over as soon as it
answers. After `wake-timeout` it gives up with `gave-up`. On a fresh login the player waits on
`hold-on`; without `hold-on` they are disconnected with `rejoin`. A server that is starting is
waited for the same way, without a wake.

**`/marmot`** (permission `marmot.admin`) lists Marmot's servers with state, players and group.
`/marmot wake <server>` wakes one.

[Sniffa Velocity](https://github.com/sniffa-studio/velocity), a Velocity fork, switches players
between servers without the loading screen when the servers allow it. The plugin works on it
unchanged.

## How it keeps servers running

Every `sync-interval-seconds`, and within half a second after any change through the file or the
API, Marmot lists its containers and works out what each server needs. Every server has its own
worker, so a slow step on one (copying a large map, downloading Paper) never holds up the others.
Marmot also follows `docker events`, so the next round starts within a couple of seconds after a
round ends.

- Every container carries the label `marmot.spec` with a fingerprint of everything that defines
  it (image, ports, memory, environment, ...). When the fingerprint changes, the container is
  recreated.
- A server counts as started once it answers a Minecraft status ping (and, with RCON, a `list`
  over RCON). Docker accepting a connection on the published port is not enough.
- A server that keeps crashing is restarted with growing pauses. After 5 restarts within 15
  minutes it counts as crash-looping and is left stopped, with its last log lines in the status
  message.
- A server that has answered RCON once and then stays silent for three minutes while its port is
  still open counts as hung: Marmot keeps its last log lines and restarts it.
- Before stopping a server with players on it, Marmot warns them and waits a few seconds.
- Containers with the label `marmot.spec` that belong to no server any more are stopped and
  removed.

Live stats (CPU, memory, players) are sampled every 15 seconds and shown on the servers in the API.

## Files on disk

```
<data-dir>/
  servers/<name>/        data of every server that is not a round (world, configs, plugins)
  run/<name>/            the current round of a round server, replaced every round
  templates/<name>/      templates, layers and maps
  artifacts/<name>/      plugin jars for the artifacts of templates
  cache/paper/           Paper builds for rounds
  cache/server/          server jars shared between rounds
  state/servers.json     servers created and changes made through the API
  state/status.json      restart and crash counters, kept across restarts of Marmot
  state/secret           random secret the RCON passwords are derived from
```

Deleting a server never deletes `servers/<name>`.

## Metrics

`GET /metrics` serves Prometheus metrics of Marmot itself: how long a comparison took and how many
failed, how long preparing a round took, how many servers run and are known, how many workers are
busy or stuck, and JVM metrics. All names start with `marmot_`.

## What Marmot touches

- Only containers with the label `marmot.spec`. Other containers on the machine, also ones with
  the same image, are never started, stopped or removed.
- Only files under `data-dir`.
- The Docker network named in `network`, which it creates when it is missing.
- With `prune-images: true`, dangling images on the machine once a day.
