// Generated from api/openapi.yaml by tools/sdk/generate.py. Do not edit.

import type { Command, CommandResult, Console, CreateServer, Discovery, Node, Server, ServerList, UpdateServer, Wake, Woken } from "./models.js";
import type { Transport } from "./transport.js";

/** One method per operation of the Marmot API. `Marmot` wraps it in a friendlier shape. */
export class MarmotApi {
  constructor(private readonly transport: Transport) {}

  /** Liveness of the Marmot process */
  async health(): Promise<string> {
    return (await this.transport.send("GET", `/healthz`, {}, undefined, [200])).body as string;
  }

  /** This document as JSON */
  async openApi(): Promise<Record<string, unknown>> {
    return (await this.transport.send("GET", `/v1/openapi.json`, {}, undefined, [200])).body as Record<string, unknown>;
  }

  /** Prometheus metrics of Marmot itself */
  async metrics(): Promise<string> {
    return (await this.transport.send("GET", `/metrics`, {}, undefined, [200])).body as string;
  }

  /** The node Marmot runs on */
  async getNode(): Promise<Node> {
    return (await this.transport.send("GET", `/v1/node`, {}, undefined, [200])).body as Node;
  }

  /** Every server of this node, from the configuration file and from the API */
  async listServers(): Promise<ServerList> {
    return (await this.transport.send("GET", `/v1/servers`, {}, undefined, [200])).body as ServerList;
  }

  /** Create a server */
  async createServer(body: CreateServer): Promise<Server> {
    return (await this.transport.send("POST", `/v1/servers`, {}, body, [201])).body as Server;
  }

  /** One server */
  async getServer(name: string): Promise<Server> {
    return (await this.transport.send("GET", `/v1/servers/${encodeURIComponent(name)}`, {}, undefined, [200])).body as Server;
  }

  /** Start or stop a server, or change its memory, environment or sleep time */
  async updateServer(name: string, body: UpdateServer): Promise<Server> {
    return (await this.transport.send("PATCH", `/v1/servers/${encodeURIComponent(name)}`, {}, body, [200])).body as Server;
  }

  /** Delete a server created through the API */
  async deleteServer(name: string): Promise<void> {
    await this.transport.send("DELETE", `/v1/servers/${encodeURIComponent(name)}`, {}, undefined, [204]);
  }

  /** Restart a running server */
  async restartServer(name: string): Promise<CommandResult> {
    return (await this.transport.send("POST", `/v1/servers/${encodeURIComponent(name)}/restart`, {}, undefined, [200, 409])).body as CommandResult;
  }

  /** Run a console command over RCON */
  async runCommand(name: string, body: Command): Promise<CommandResult> {
    return (await this.transport.send("POST", `/v1/servers/${encodeURIComponent(name)}/command`, {}, body, [200, 409])).body as CommandResult;
  }

  /** The last lines of the server log */
  async getConsole(name: string, lines?: number): Promise<Console> {
    return (await this.transport.send("GET", `/v1/servers/${encodeURIComponent(name)}/console`, { lines }, undefined, [200])).body as Console;
  }

  /** Start a stopped server because a player wants to join it */
  async wake(body: Wake): Promise<Woken> {
    return (await this.transport.send("POST", `/v1/wake`, {}, body, [200, 202])).body as Woken;
  }

  /** Every server with the address a proxy should use for it */
  async discovery(): Promise<Discovery> {
    return (await this.transport.send("GET", `/v1/discovery`, {}, undefined, [200])).body as Discovery;
  }
}
