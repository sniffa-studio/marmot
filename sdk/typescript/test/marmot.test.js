import assert from "node:assert/strict";
import { after, before, test } from "node:test";
import {
  ConflictError,
  InvalidRequestError,
  Marmot,
  MarmotError,
  NotFoundError,
  UnauthorizedError,
} from "../dist/index.js";
import { TOKEN, startServer } from "./server.js";

let server;
let marmot;

before(async () => {
  server = await startServer();
  marmot = Marmot.connect(server.url, TOKEN);
});

after(async () => {
  await server.stop();
});

test("lists the servers from the configuration file", async () => {
  assert.equal(await marmot.healthy(), true);
  const lobby = (await marmot.servers.list()).find((s) => s.name === "lobby");
  assert.equal(lobby.origin, "config");
  assert.equal(lobby.port, 25566);
});

test("creates, changes and deletes a server", async () => {
  const created = await marmot.servers.create({ name: "ts-game-1", port: 25611, template: "game" });
  assert.equal(created.origin, "api");
  assert.equal(created.desiredState, "running");
  assert.equal(created.sleepAfterSeconds, 300);

  const game = marmot.server("ts-game-1");
  const running = await game.awaitRunning({ timeoutMs: 10_000, intervalMs: 100 });
  assert.equal(running.status, "running");
  assert.equal(running.players.max, 20);

  assert.equal((await game.sleepAfter("10m")).sleepAfterSeconds, 600);
  assert.equal((await game.sleepAfter("off")).sleepAfterSeconds, 0);

  await game.delete();
  await assert.rejects(game.get(), NotFoundError);
});

test("a server woken right after sleeping is starting until it runs", async () => {
  await marmot.servers.create({ name: "ts-nap", port: 25613 });
  const nap = marmot.server("ts-nap");
  await nap.awaitRunning({ timeoutMs: 10_000, intervalMs: 100 });

  assert.equal((await nap.sleep()).status, "stopping");
  assert.equal((await nap.start()).status, "starting");
  assert.notEqual((await nap.get()).status, "running");
  assert.equal((await nap.awaitRunning({ timeoutMs: 10_000, intervalMs: 100 })).status, "running");
  await nap.delete();
});

test("runs commands and reads the console", async () => {
  await marmot.servers.create({ name: "ts-cmd", port: 25612 });
  const cmd = marmot.server("ts-cmd");
  await cmd.awaitRunning({ timeoutMs: 10_000, intervalMs: 100 });

  assert.match((await cmd.command("list")).output, /players online/);
  const lines = await cmd.console(2);
  assert.equal(lines.length, 2);
  assert.match(lines[1], /Done/);
  assert.equal((await cmd.restart()).success, true);

  await cmd.stop();
  assert.equal((await cmd.command("list")).success, false);
  await cmd.delete();
});

test("wakes a sleeping server", async () => {
  await marmot.servers.create({ name: "ts-sleepy", port: 25613, state: "asleep" });
  const sleepy = marmot.server("ts-sleepy");
  assert.equal((await sleepy.get()).desiredState, "asleep");

  assert.equal((await sleepy.wake()).starting, true);
  assert.equal((await sleepy.wake()).starting, false);
  assert.equal((await sleepy.get()).desiredState, "running");

  assert.equal((await sleepy.sleep()).desiredState, "asleep");
  const found = (await marmot.discovery()).servers.find((s) => s.name === "ts-sleepy");
  assert.equal(found.state, "asleep");
  await sleepy.delete();
});

test("reports errors with their status", async () => {
  await assert.rejects(marmot.server("nope").get(), (error) => {
    assert.ok(error instanceof NotFoundError);
    assert.equal(error.status, 404);
    assert.match(error.message, /nope/);
    return true;
  });
  await assert.rejects(marmot.wake("nope"), NotFoundError);
  await assert.rejects(marmot.server("lobby").sleepAfter("soon"), (error) => {
    assert.ok(error instanceof InvalidRequestError);
    assert.match(error.message, /sleep-after/);
    return true;
  });
  await assert.rejects(marmot.servers.create({ name: "lobby", port: 26000 }), ConflictError);
});

test("refuses a wrong token", async () => {
  const stranger = Marmot.connect(server.url, "wrong");
  await assert.rejects(stranger.node(), UnauthorizedError);
  assert.equal(await stranger.healthy(), true);
});

test("reads the node", async () => {
  assert.deepEqual((await marmot.node()).templates, ["game"]);
});

test("cannot reach a missing marmot", async () => {
  const gone = Marmot.connect("http://127.0.0.1:1", "x", { timeoutMs: 2_000 });
  await assert.rejects(gone.node(), (error) => {
    assert.ok(error instanceof MarmotError);
    assert.equal(error.status, 0);
    assert.match(error.message, /could not reach/);
    return true;
  });
  assert.equal(await gone.healthy(), false);
});
