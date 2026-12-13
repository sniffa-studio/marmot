import { spawn } from "node:child_process";
import { fileURLToPath } from "node:url";
import { createInterface } from "node:readline";

export const TOKEN = "sdk-test-token";

const defaultScript = fileURLToPath(new URL("../../../build/test-server/run", import.meta.url));

export function startServer() {
  const script = process.env.MARMOT_TEST_SERVER ?? defaultScript;
  const child = spawn(script, ["--port", "0", "--token", TOKEN], { stdio: ["ignore", "pipe", "inherit"] });
  return new Promise((resolve, reject) => {
    const lines = createInterface({ input: child.stdout });
    lines.on("line", (line) => {
      if (line.startsWith("listening on ")) {
        resolve({ url: `http://127.0.0.1:${line.slice("listening on ".length).trim()}`, stop: () => stop(child) });
      }
    });
    child.on("error", reject);
    child.on("exit", (code) => reject(new Error(`the test server stopped with ${code} before it listened`)));
  });
}

function stop(child) {
  return new Promise((resolve) => {
    child.on("exit", resolve);
    child.kill("SIGTERM");
  });
}
