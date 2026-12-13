// Generated from api/openapi.yaml by tools/sdk/generate.py. Do not edit.

/** asleep is stopped because nobody played for sleep-after; a wake or a change to running starts it again */
export type State = "running" | "stopped" | "asleep";

export type ServerOrigin = "config" | "api";

export type ServerStatus = "starting" | "running" | "stopping" | "stopped" | "failed";

export type DiscoveredState = "running" | "starting" | "stopped" | "asleep" | "failed";

export interface Problem {
  error: string;
}

export interface CreateServer {
  name: string;
  image?: string;
  /** The server software, as itzg/minecraft-server or itzg/mc-proxy understand it */
  type?: string;
  version?: string;
  port: number;
  memoryMb?: number;
  env?: Record<string, string>;
  state?: State;
  rcon?: boolean;
  /** Defaults to port + 10000 */
  rconPort?: number;
  /** Listen on every interface in online mode instead of on 127.0.0.1 behind a proxy */
  exposed?: boolean;
  template?: string;
  layers?: string[];
  /** Stop the server after it was empty this long, like 45s, 10m or 1h30m, or off */
  sleepAfter?: string;
}

export interface UpdateServer {
  state?: State;
  memoryMb?: number;
  env?: Record<string, string>;
  /** Stop the server after it was empty this long, like 45s, 10m or 1h30m, or off */
  sleepAfter?: string;
}

export interface Players {
  online: number;
  max: number;
}

export interface Server {
  name: string;
  origin: ServerOrigin;
  image: string;
  type: string;
  version: string;
  port: number;
  rconPort: number;
  memoryMb: number;
  env: Record<string, string>;
  desiredState: State;
  status: ServerStatus;
  message?: string;
  template?: string;
  proxy: boolean;
  exposed: boolean;
  cpuPercent?: number;
  memoryUsedMb?: number;
  players?: Players;
  /** 0 when the server never goes to sleep */
  sleepAfterSeconds: number;
  reportedAt?: string;
}

export interface ServerList {
  servers: Server[];
}

export interface Command {
  command: string;
}

export interface CommandResult {
  success: boolean;
  output: string;
}

export interface Console {
  lines: string[];
}

export interface Wake {
  server: string;
  player?: string;
  uuid?: string;
}

export interface Woken {
  server: string;
  starting: boolean;
}

export interface Capacity {
  freeDiskMb?: number;
  totalDiskMb?: number;
  availableMemoryMb?: number;
  totalMemoryMb?: number;
  cpuPercent?: number;
}

export interface Node {
  node: string;
  network: string;
  servers: number;
  templates?: string[];
  capacity?: Capacity;
}

export interface Discovered {
  name: string;
  /** The template the server is made from, servers of one template stand in for each other */
  group?: string;
  state: DiscoveredState;
  /** The server answers status pings and takes players */
  ready: boolean;
  proxy: boolean;
  players: number;
  maxPlayers: number;
  address: string;
  hostAddress: string;
}

export interface Discovery {
  node: string;
  servers: Discovered[];
}
