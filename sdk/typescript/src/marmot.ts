import { MarmotApi } from "./api.js";
import { MarmotError } from "./errors.js";
import type { CommandResult, CreateServer, Discovery, Node, Server, UpdateServer, Woken } from "./models.js";
import { FetchTransport, type FetchTransportOptions, type Transport } from "./transport.js";

export interface ConnectOptions extends Omit<FetchTransportOptions, "url" | "token"> {
  transport?: Transport;
}

export class Marmot {
  readonly api: MarmotApi;
  readonly servers: Servers;

  constructor(transport: Transport) {
    this.api = new MarmotApi(transport);
    this.servers = new Servers(this.api);
  }

  static connect(url: string, token?: string, options: ConnectOptions = {}): Marmot {
    return new Marmot(options.transport ?? new FetchTransport({ ...options, url, token }));
  }

  server(name: string): ServerHandle {
    return new ServerHandle(this.api, name);
  }

  node(): Promise<Node> {
    return this.api.getNode();
  }

  discovery(): Promise<Discovery> {
    return this.api.discovery();
  }

  wake(server: string): Promise<Woken> {
    return this.api.wake({ server });
  }

  async healthy(): Promise<boolean> {
    try {
      return (await this.api.health()).trim() === "ok";
    } catch {
      return false;
    }
  }
}

export class Servers {
  constructor(private readonly api: MarmotApi) {}

  async list(): Promise<Server[]> {
    return (await this.api.listServers()).servers;
  }

  create(server: CreateServer): Promise<Server> {
    return this.api.createServer(server);
  }
}

export interface AwaitOptions {
  timeoutMs?: number;
  intervalMs?: number;
}

export class ServerHandle {
  constructor(
    private readonly api: MarmotApi,
    readonly name: string,
  ) {}

  get(): Promise<Server> {
    return this.api.getServer(this.name);
  }

  update(change: UpdateServer): Promise<Server> {
    return this.api.updateServer(this.name, change);
  }

  start(): Promise<Server> {
    return this.update({ state: "running" });
  }

  stop(): Promise<Server> {
    return this.update({ state: "stopped" });
  }

  sleep(): Promise<Server> {
    return this.update({ state: "asleep" });
  }

  sleepAfter(duration: string): Promise<Server> {
    return this.update({ sleepAfter: duration });
  }

  wake(): Promise<Woken> {
    return this.api.wake({ server: this.name });
  }

  restart(): Promise<CommandResult> {
    return this.api.restartServer(this.name);
  }

  command(command: string): Promise<CommandResult> {
    return this.api.runCommand(this.name, { command });
  }

  async console(lines = 200): Promise<string[]> {
    return (await this.api.getConsole(this.name, lines)).lines;
  }

  delete(): Promise<void> {
    return this.api.deleteServer(this.name);
  }

  async awaitRunning(options: AwaitOptions = {}): Promise<Server> {
    const timeoutMs = options.timeoutMs ?? 180_000;
    const intervalMs = options.intervalMs ?? 1_000;
    const deadline = Date.now() + timeoutMs;
    for (;;) {
      const server = await this.get();
      if (server.status === "running") {
        return server;
      }
      if (server.status === "failed") {
        throw new MarmotError(0, `${this.name} failed to start: ${server.message ?? "no reason given"}`);
      }
      if (Date.now() > deadline) {
        throw new MarmotError(0, `${this.name} did not start within ${Math.round(timeoutMs / 1000)}s`);
      }
      await new Promise((resolve) => setTimeout(resolve, intervalMs));
    }
  }
}
