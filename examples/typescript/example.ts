import { ConflictError, Marmot } from "marmot-sdk";

const name = process.env.MARMOT_SERVER || "example-1";
const marmot = Marmot.connect(process.env.MARMOT_URL || "http://127.0.0.1:8742", process.env.MARMOT_TOKEN);

try {
  await marmot.servers.create({
    name,
    port: Number(process.env.MARMOT_PORT || 25600),
    template: process.env.MARMOT_TEMPLATE || "minigame",
  });
  console.log(`created ${name}`);
} catch (error) {
  if (!(error instanceof ConflictError)) throw error;
  await marmot.server(name).start();
  console.log(`${name} exists already, starting it`);
}

const server = marmot.server(name);
await server.awaitRunning({ timeoutMs: 180_000 });
console.log(`${name} is running`);
console.log(`list: ${(await server.command("list")).output}`);
await server.sleep();
console.log(`${name} is asleep, wake it with POST /v1/wake or a join through the proxy`);
