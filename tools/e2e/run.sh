#!/usr/bin/env bash
set -euo pipefail

ROOT=$(cd "$(dirname "$0")/../.." && pwd)
WORK=${E2E_WORK:-$ROOT/.e2e-work}
NET=marmot-e2e
IMAGE=marmot-e2e:local
PAPER=${PAPER_VERSION:-1.21.11}
VELOCITY=${VELOCITY_VERSION:-3.5.1}
MINEFLAYER=${MINEFLAYER_VERSION:-4.39.1}
NODE_IMAGE=${NODE_IMAGE:-node:22-bookworm-slim}
SLEEP_AFTER_SECONDS=${SLEEP_AFTER_SECONDS:-45}
PROXY_PORT=${PROXY_PORT:-25695}
LOBBY_PORT=${LOBBY_PORT:-25696}
GAME_PORT=${GAME_PORT:-25697}
API_PORT=${API_PORT:-18744}
SERVERS=(marmot-e2e-proxy marmot-e2e-lobby marmot-e2e-game-1)
CONTAINERS=(marmot-e2e-bot marmot-e2e-marmot "${SERVERS[@]}")

RESULTS=$WORK/results
SUMMARY=$RESULTS/summary.txt
FAILED=0
BUILT_IMAGE=0

log() { printf '\033[36m[e2e]\033[0m %s\n' "$*"; }
ok() { printf '  ok   %s\n' "$*" | tee -a "$SUMMARY"; }
fail() { printf '  FAIL %s\n' "$*" | tee -a "$SUMMARY"; FAILED=1; }

api() {
  curl -fsS -H "Authorization: Bearer $TOKEN" "http://127.0.0.1:$API_PORT$1"
}

field() {
  api /v1/discovery | python3 -c '
import json, sys
name, key = sys.argv[1], sys.argv[2]
for server in json.load(sys.stdin)["servers"]:
    if server["name"] == name:
        print(str(server[key]).lower())
' "$1" "$2"
}

desired() {
  api "/v1/servers/$1" | python3 -c 'import json, sys; print(json.load(sys.stdin)["desiredState"])'
}

wait_for() {
  local what=$1 seconds=$2
  shift 2
  local deadline=$((SECONDS + seconds))
  until "$@" >/dev/null 2>&1; do
    if ((SECONDS >= deadline)); then
      fail "$what (gave up after ${seconds}s)"
      return 1
    fi
    sleep 2
  done
}

is_state() { [[ "$(field "$1" state)" == "$2" ]]; }
is_desired() { [[ "$(desired "$1")" == "$2" ]]; }
log_has() {
  local output
  output=$(docker logs "$1" 2>&1)
  grep -qF -- "$2" <<<"$output"
}
proxy_log_has() { log_has marmot-e2e-proxy "$1"; }
container_gone() { ! docker inspect "$1" >/dev/null 2>&1; }

collect() {
  mkdir -p "$RESULTS"
  for name in "${CONTAINERS[@]}"; do
    docker logs "$name" >"$RESULTS/$name.log" 2>&1 || true
  done
}

cleanup() {
  collect
  if [[ "${KEEP:-0}" == 1 ]]; then
    log "KEEP=1, leaving ${CONTAINERS[*]} and network $NET"
    return
  fi
  log "cleaning up"
  for name in marmot-e2e-bot marmot-e2e-marmot "${SERVERS[@]}"; do
    docker rm -f -v "$name" >/dev/null 2>&1 || true
  done
  docker network rm "$NET" >/dev/null 2>&1 || true
  if ((BUILT_IMAGE)); then
    docker image rm "$IMAGE" >/dev/null 2>&1 || true
  fi
}

preflight() {
  for name in "${CONTAINERS[@]}"; do
    if docker inspect "$name" >/dev/null 2>&1; then
      echo "container $name exists, remove it or run with other names first" >&2
      exit 2
    fi
  done
  if docker network inspect "$NET" >/dev/null 2>&1; then
    echo "network $NET exists, remove it first" >&2
    exit 2
  fi
  for port in "$PROXY_PORT" "$LOBBY_PORT" "$GAME_PORT" "$API_PORT" $((LOBBY_PORT + 10000)) $((GAME_PORT + 10000)); do
    if [[ -n "$(ss -ltnH "sport = :$port")" ]]; then
      echo "port $port is taken, set the *_PORT variables" >&2
      exit 2
    fi
  done
}

build() {
  if [[ "${SKIP_BUILD:-0}" != 1 ]]; then
    log "building the plugin and the image"
    (cd "$ROOT" && ./gradlew -q --no-daemon :velocity:jar)
    docker build -q -t "$IMAGE" "$ROOT" >/dev/null
    BUILT_IMAGE=1
  fi
  PLUGIN=$(ls "$ROOT"/velocity/build/libs/marmot-velocity-*.jar | head -n 1)
}

prepare() {
  rm -rf "$WORK/data" "$RESULTS"
  mkdir -p "$RESULTS" "$WORK/data/templates/game"
  local proxy=$WORK/data/servers/marmot-e2e-proxy
  mkdir -p "$proxy/plugins/marmot-velocity"
  TOKEN=$(head -c 24 /dev/urandom | od -An -tx1 | tr -d ' \n')
  printf '%s' "$TOKEN" >"$WORK/token"
  chmod 644 "$WORK/token"
  head -c 24 /dev/urandom | od -An -tx1 | tr -d ' \n' >"$proxy/forwarding.secret"
  cp "$PLUGIN" "$proxy/plugins/"
  cp "$WORK/token" "$proxy/plugins/marmot-velocity/token"
  cat >"$proxy/plugins/marmot-velocity/config.yml" <<YAML
marmot:
  url: http://marmot-e2e-marmot:8742
  token-file: token
poll-interval: 2s
address: network
hold-on: marmot-e2e-lobby
wake-timeout: 3m
YAML
  cat >"$proxy/velocity.toml" <<TOML
config-version = "2.7"
bind = "0.0.0.0:25577"
motd = "<gray>marmot e2e"
show-max-players = 20
online-mode = false
force-key-authentication = false
player-info-forwarding-mode = "modern"
forwarding-secret-file = "forwarding.secret"

[servers]
marmot-e2e-lobby = "marmot-e2e-lobby:25565"
try = ["marmot-e2e-lobby"]

[forced-hosts]
TOML
  cat >"$WORK/marmot.yml" <<YAML
node: e2e
data-dir: $WORK/data
network: $NET
reach: network
api:
  listen: 0.0.0.0:8742
  token-file: /etc/marmot/token
templates:
  game:
    version: "$PAPER"
    memory-mb: 1536
    sleep-after: ${SLEEP_AFTER_SECONDS}s
servers:
  marmot-e2e-proxy:
    type: VELOCITY
    port: $PROXY_PORT
    memory-mb: 768
    env:
      VELOCITY_VERSION: "$VELOCITY"
  marmot-e2e-lobby:
    version: "$PAPER"
    port: $LOBBY_PORT
    memory-mb: 1536
  marmot-e2e-game-1:
    template: game
    port: $GAME_PORT
    state: asleep
YAML
  chown -R 1000:1000 "$WORK/data"
}

start_marmot() {
  local args=()
  if [[ -n "${E2E_SUBNET:-}" ]]; then
    args=(--subnet "$E2E_SUBNET")
  fi
  docker network create "${args[@]}" "$NET" >/dev/null
  docker run -d --name marmot-e2e-marmot --network "$NET" \
    --group-add "$(getent group docker | cut -d: -f3)" \
    -v /var/run/docker.sock:/var/run/docker.sock \
    -v "$WORK/data:$WORK/data" \
    -v "$WORK/marmot.yml:/etc/marmot/marmot.yml:ro" \
    -v "$WORK/token:/etc/marmot/token:ro" \
    -p "127.0.0.1:$API_PORT:8742" \
    "$IMAGE" >/dev/null
}

run_bot() {
  docker run -d --name marmot-e2e-bot --network "$NET" \
    -e HOST=marmot-e2e-proxy -e PORT=25577 -e VERSION="$PAPER" -e TARGET=game -e NAME=MarmotBot \
    -v "$ROOT/tools/e2e/bot.js:/bot/bot.js:ro" -w /bot \
    "$NODE_IMAGE" sh -c "npm install --silent --no-audit --no-fund mineflayer@$MINEFLAYER >/dev/null 2>&1 && node bot.js" \
    >/dev/null
}

main() {
  preflight
  build
  trap cleanup EXIT
  prepare
  : >"$SUMMARY"
  start_marmot
  log "marmot is up, waiting for the proxy and the lobby"
  wait_for "marmot answers" 60 api /v1/node && ok "marmot answers on its api"
  wait_for "lobby is running" 300 is_state marmot-e2e-lobby running && ok "lobby is running"
  wait_for "proxy is running" 300 is_state marmot-e2e-proxy running && ok "proxy is running"
  if is_state marmot-e2e-game-1 asleep && container_gone marmot-e2e-game-1; then
    ok "game-1 starts asleep, no container"
  else
    fail "game-1 should start asleep without a container"
  fi
  wait_for "the plugin registered game-1" 90 proxy_log_has "registered marmot-e2e-game-1" \
    && ok "the plugin registered marmot-e2e-game-1, which is not in velocity.toml"
  wait_for "the plugin registered the group" 30 proxy_log_has "registered game at" \
    && ok "the plugin registered the group game"
  if grep -q game "$WORK/data/servers/marmot-e2e-proxy/velocity.toml"; then
    fail "velocity.toml mentions game"
  fi

  log "bot joins and asks for /server game"
  run_bot
  local joined_at=$SECONDS
  wait_for "the bot reached the lobby" 180 proxy_log_has "MarmotBot -> marmot-e2e-lobby has connected" \
    && ok "the bot landed on the lobby"
  wait_for "game-1 is woken" 60 is_desired marmot-e2e-game-1 running && ok "game-1 was woken by the plugin"
  local asked_at=$SECONDS
  wait_for "the bot is on game-1" 300 proxy_log_has "MarmotBot -> marmot-e2e-game-1 has connected" \
    && ok "the bot was held and moved to game-1 after $((SECONDS - asked_at))s"
  if log_has marmot-e2e-bot '"event":"actionbar","detail":"marmot-e2e-game-1 is starting'; then
    ok "the bot saw the countdown in its action bar"
  else
    fail "no action bar countdown reached the bot"
  fi
  wait_for "the bot finished" 60 sh -c "! docker ps -q --filter name=^marmot-e2e-bot$ | grep -q ."
  if [[ "$(docker inspect -f '{{.State.ExitCode}}' marmot-e2e-bot)" == 0 ]]; then
    ok "the bot switched servers and left cleanly"
  else
    fail "the bot did not finish cleanly"
  fi

  log "waiting for game-1 to fall asleep (${SLEEP_AFTER_SECONDS}s empty)"
  local left_at=$SECONDS
  wait_for "game-1 falls asleep" $((SLEEP_AFTER_SECONDS + 90)) is_desired marmot-e2e-game-1 asleep \
    && ok "game-1 fell asleep $((SECONDS - left_at))s after the bot left"
  wait_for "game-1 container is gone" 60 container_gone marmot-e2e-game-1 && ok "game-1 container was removed"
  wait_for "discovery shows asleep" 10 is_state marmot-e2e-game-1 asleep && ok "discovery shows game-1 asleep"
  log "total $((SECONDS - joined_at))s since the bot joined"

  if ((FAILED)); then
    printf '\033[31m[e2e] FAIL\033[0m, see %s\n' "$RESULTS"
    exit 1
  fi
  printf '\033[32m[e2e] PASS\033[0m\n'
}

main "$@"
