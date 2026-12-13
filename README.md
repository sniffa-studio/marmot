# Marmot

Run Minecraft servers in Docker from a YAML file or a REST API. Servers sleep when nobody needs
them and wake when a player wants to join.

Status: early. It runs a real network every day, but the configuration and the API may still
change before 1.0.

## What it does

- Keeps the containers on one machine in line with what you wrote down: starts what is missing,
  stops what should be stopped, recreates what changed and removes what you deleted.
- Restarts a crashed server, gives up on one that crash-loops, restarts one that hangs.
- Runs minigame rounds from a template folder: every round starts from a fresh copy.
- A REST API with a bearer token to create, start, stop, restart and delete servers, run console
  commands and read the log. An OpenAPI 3.1 document describes it.
- `POST /v1/wake` starts a stopped server when a player heads for it.

Servers run on the images [itzg/minecraft-server](https://github.com/itzg/docker-minecraft-server)
and [itzg/mc-proxy](https://github.com/itzg/docker-mc-proxy).

## Quick start

```sh
sudo install -d -o 1000 -g 1000 /var/lib/marmot
sudo install -d /etc/marmot
openssl rand -hex 32 | sudo install -m 600 -o 1000 -g 1000 /dev/stdin /etc/marmot/token
sudo cp marmot.example.yml /etc/marmot/marmot.yml

docker build -t marmot .
docker run -d --name marmot --restart unless-stopped \
  --group-add "$(getent group docker | cut -d: -f3)" \
  -v /var/run/docker.sock:/var/run/docker.sock \
  -v /var/lib/marmot:/var/lib/marmot \
  -v /etc/marmot:/etc/marmot:ro \
  -e MARMOT_API_TOKEN_FILE=/etc/marmot/token \
  -p 127.0.0.1:8742:8742 \
  marmot
```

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

Everything else, the configuration reference and the API, is in [docs/README.md](docs/README.md).

## Building

Java 25. `./gradlew build` runs the tests, `./gradlew installDist` puts a runnable copy in
`build/install/marmot`.

## License

MIT
