// Calls to the DailyBoard server (techomato-dailyboard-api). Every call carries the Firebase sign-in token.
import type { Change, Page, Remote, Server } from "./sync";

/** The server's address, e.g. https://dailyboard-api.techomato.com. Without it the app stays on this device only. */
export const API_URL = (process.env.EXPO_PUBLIC_API_URL ?? "").replace(/\/+$/, "");
export const apiOn = !!API_URL;

export class ApiError extends Error {
  status: number; code: string; // status 0: no connection
  constructor(status: number, code: string, message: string) { super(message); this.status = status; this.code = code; }
}

type Token = (refresh?: boolean) => Promise<string | null>;

async function call<T>(token: Token, method: string, path: string, body?: unknown, retried = false): Promise<T> {
  const t = await token(retried);
  if (!t) throw new ApiError(401, "signed_out", "Not signed in");
  const ctl = new AbortController(), timer = setTimeout(() => ctl.abort(), 15_000);
  let res: Response;
  try {
    res = await fetch(API_URL + path, { method, signal: ctl.signal, headers: { Authorization: "Bearer " + t, ...(body === undefined ? {} : { "Content-Type": "application/json" }) }, body: body === undefined ? undefined : JSON.stringify(body) });
  } catch { throw new ApiError(0, "network", "No connection"); } finally { clearTimeout(timer); }
  if (res.status === 401 && !retried) return call(token, method, path, body, true); // the token may have just expired
  const text = await res.text();
  let data: unknown = null;
  try { data = text ? JSON.parse(text) : null; } catch { data = null; }
  if (!res.ok) { const e = (data ?? {}) as { error?: string; message?: string }; throw new ApiError(res.status, e.error ?? "http_" + res.status, e.message ?? "Server error"); }
  return data as T;
}

/** The sync calls, for the engine. */
export function server(token: Token): Server {
  return {
    pull: (since, limit) => call<Page>(token, "GET", `/v1/sync?since=${since}&limit=${limit}`),
    push: (device, changes: Change[]) => call<{ applied: { col: string; id: string; ver: number }[]; conflicts: Remote[] | null }>(token, "POST", "/v1/sync", { device, changes }).then((r) => ({ applied: r.applied ?? [], conflicts: r.conflicts ?? [] })),
  };
}

export type Device = { id: string; platform: "android" | "ios" | "web"; kind: "fcm" | "expo" | "none"; token: string };
export const registerDevice = (token: Token, d: Device) => call<unknown>(token, "POST", "/v1/devices", d);
export const removeDevice = (token: Token, id: string) => call<unknown>(token, "DELETE", "/v1/devices/" + encodeURIComponent(id));
export const putReminders = (token: Token, id: string, items: { at: number; title: string; body: string; loud: boolean }[]) =>
  call<unknown>(token, "PUT", `/v1/devices/${encodeURIComponent(id)}/reminders`, { items });
/** Deletes everything the server holds for this account. */
export const deleteServerData = (token: Token) => call<unknown>(token, "DELETE", "/v1/account");
