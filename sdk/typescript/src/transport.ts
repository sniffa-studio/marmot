import { MarmotError } from "./errors.js";

export interface Response {
  status: number;
  body: unknown;
}

export type Query = Record<string, string | number | boolean | undefined>;

export interface Transport {
  send(method: string, path: string, query: Query, body: unknown, expected: number[]): Promise<Response>;
}

export interface FetchTransportOptions {
  url: string;
  token?: string;
  timeoutMs?: number;
  fetch?: typeof fetch;
}

export class FetchTransport implements Transport {
  private readonly baseUrl: string;
  private readonly token?: string;
  private readonly timeoutMs: number;
  private readonly fetcher: typeof fetch;

  constructor(options: FetchTransportOptions) {
    this.baseUrl = options.url.replace(/\/+$/, "");
    this.token = options.token;
    this.timeoutMs = options.timeoutMs ?? 30_000;
    this.fetcher = options.fetch ?? globalThis.fetch;
  }

  async send(method: string, path: string, query: Query, body: unknown, expected: number[]): Promise<Response> {
    const url = new URL(this.baseUrl + path);
    for (const [key, value] of Object.entries(query)) {
      if (value !== undefined) {
        url.searchParams.set(key, String(value));
      }
    }
    const headers: Record<string, string> = { Accept: "application/json" };
    if (this.token) {
      headers.Authorization = `Bearer ${this.token}`;
    }
    if (body !== undefined) {
      headers["Content-Type"] = "application/json";
    }
    let response: globalThis.Response;
    try {
      response = await this.fetcher(url, {
        method,
        headers,
        body: body === undefined ? undefined : JSON.stringify(body),
        signal: AbortSignal.timeout(this.timeoutMs),
      });
    } catch (cause) {
      throw new MarmotError(0, `could not reach Marmot at ${this.baseUrl}: ${String(cause)}`, { cause });
    }
    const text = await response.text();
    const json = (response.headers.get("Content-Type") ?? "").includes("json");
    let parsed: unknown = text === "" ? undefined : text;
    if (json && text !== "") {
      try {
        parsed = JSON.parse(text);
      } catch (cause) {
        throw new MarmotError(0, "unexpected answer from Marmot: not valid JSON", { cause });
      }
    }
    if (expected.includes(response.status)) {
      return { status: response.status, body: parsed };
    }
    throw MarmotError.of(response.status, problem(parsed, response.status));
  }
}

function problem(parsed: unknown, status: number): string {
  if (parsed && typeof parsed === "object") {
    const record = parsed as Record<string, unknown>;
    if (typeof record.error === "string") {
      return record.error;
    }
    if (typeof record.output === "string") {
      return record.output;
    }
  }
  return `HTTP ${status}`;
}
