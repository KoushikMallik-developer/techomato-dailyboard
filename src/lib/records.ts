// The board as separate synced items ("records"), and the field-by-field merge used when two phones changed the same item.
// Pure (no React Native imports) so scripts/check-records.ts can run it in Node.
import { load } from "../store/load";
import { State } from "../store/types";

/** Lists whose items sync one by one. Each item is the record "<list>/<id>". */
export const LISTS = ["habits", "personal", "office", "spend", "goals", "journal", "events", "watch", "notes", "learn", "proj", "alarms", "dates", "bills", "shop", "subs", "docs", "trips", "meds", "weight"] as const;
export type ListKey = (typeof LISTS)[number];
/** Kept on this phone only: what has already rung here, snoozes, and the next id this phone hands out. */
export const LOCAL = ["fired", "snz", "nid"] as const;
export type Local = Pick<State, (typeof LOCAL)[number]>;

const isList = (k: string): k is ListKey => (LISTS as readonly string[]).includes(k);
const isLocal = (k: string) => (LOCAL as readonly string[]).includes(k);

/** JSON with object keys sorted, so the same content always gives the same text and comparing text compares content. */
export function stable(v: unknown): string {
  return JSON.stringify(v, (_k, x) => (x && typeof x === "object" && !Array.isArray(x) ? Object.keys(x).sort().reduce((o, k) => { o[k] = (x as Record<string, unknown>)[k]; return o; }, {} as Record<string, unknown>) : x));
}

export const recKey = (col: string, id: string) => col + "/" + id;
export const splitKey = (k: string): [string, string] => { const i = k.indexOf("/"); return [k.slice(0, i), k.slice(i + 1)]; };

/** The board as records: one per list item, one per setting ("meta/<field>"), and one per list holding its order ("order/<list>"). */
export function toRecords(s: State): Map<string, string> {
  const out = new Map<string, string>(), S = s as unknown as Record<string, unknown>;
  for (const k of Object.keys(S)) {
    if (isLocal(k) || S[k] === undefined) continue;
    if (isList(k)) {
      const L = S[k] as { id: number }[];
      L.forEach((it) => out.set(recKey(k, String(it.id)), stable(it)));
      out.set(recKey("order", k), stable(L.map((it) => it.id)));
    } else out.set(recKey("meta", k), stable(S[k]));
  }
  return out;
}

/** Builds the board from records. Returns null when there is nothing to build from (no settings at all). */
export function fromRecords(recs: Map<string, string>, local: Partial<Local>): State | null {
  const S: Record<string, unknown> = {}, items: Record<string, Map<string, unknown>> = {}, orders: Record<string, (string | number)[]> = {};
  let any = false;
  recs.forEach((json, key) => {
    const [col, id] = splitKey(key);
    let v: unknown;
    try { v = JSON.parse(json); } catch { return; } // one broken record must not lose the rest
    if (col === "meta") { S[id] = v; any = true; }
    else if (col === "order") { if (Array.isArray(v)) orders[id] = v; }
    else if (isList(col)) (items[col] ??= new Map()).set(id, v);
  });
  if (!any) return null;
  for (const k of LISTS) {
    const m = items[k] ?? new Map<string, unknown>(), out: unknown[] = [];
    for (const id of orders[k] ?? []) { const key = String(id); if (m.has(key)) { out.push(m.get(key)); m.delete(key); } }
    [...m.entries()].sort((a, b) => Number(a[0]) - Number(b[0])).forEach(([, v]) => out.push(v)); // items whose place in the list was lost to a clash go last
    S[k] = out;
  }
  Object.assign(S, local);
  if (!S.order) S.order = [];
  if (!S.health) S.health = { water: {}, sleep: {} };
  return load(JSON.stringify(S)); // fills missing fields, drops bad ones and rolls repeats forward, as for saved data
}

// ---- merging -------------------------------------------------------------

const same = (a: unknown, b: unknown) => (a === undefined || b === undefined ? a === b : stable(a) === stable(b));
const isObj = (v: unknown): v is Record<string, unknown> => !!v && typeof v === "object" && !Array.isArray(v);
const prim = (v: unknown) => typeof v === "string" || typeof v === "number";
const idOf = (v: unknown) => (isObj(v) && prim(v.id) ? String(v.id) : undefined);
const uniq = (a: string[]) => new Set(a).size === a.length;

/** Merges two edited versions of a list of ids or names: both sides' additions and removals are kept, in local order. */
export function mergeOrder<T>(base: T[], local: T[], remote: T[], key: (x: T) => string = String): T[] {
  const kb = new Set(base.map(key)), kl = new Set(local.map(key)), kr = new Set(remote.map(key));
  const out = local.filter((x) => !(kb.has(key(x)) && !kr.has(key(x)))); // the other side removed it
  remote.forEach((x, i) => {
    const k = key(x);
    if (kb.has(k) || kl.has(k)) return; // only items the other side added
    let at = 0; // after the nearest earlier remote item that is already placed
    for (let j = i - 1; j >= 0; j--) { const p = out.findIndex((y) => key(y) === key(remote[j])); if (p >= 0) { at = p + 1; break; } }
    out.splice(at, 0, x);
  });
  return out;
}

/** Three-way merge. base: the last version both sides agreed on (undefined when unknown). Changes made on only one side are kept;
 * where both sides changed the same field, the local change wins. Objects merge key by key, lists of ids or names merge as sets,
 * lists of items with an id merge item by item; any other list is taken whole from the side that changed it. */
export function merge3(base: unknown, local: unknown, remote: unknown): unknown {
  if (same(local, remote)) return local;
  if (base !== undefined && same(base, local)) return remote;
  if (base !== undefined && same(base, remote)) return local;
  if (isObj(local) && isObj(remote)) {
    const b = isObj(base) ? base : {}, out: Record<string, unknown> = {};
    for (const k of new Set([...Object.keys(local), ...Object.keys(remote)])) {
      const bk = isObj(base) ? b[k] : undefined;
      const v = k in local && k in remote ? merge3(bk, local[k], remote[k]) : k in local ? (bk !== undefined && same(bk, local[k]) ? undefined : local[k]) : bk !== undefined && same(bk, remote[k]) ? undefined : remote[k];
      if (v !== undefined) out[k] = v;
    }
    return out;
  }
  if (Array.isArray(local) && Array.isArray(remote)) {
    const b = Array.isArray(base) ? base : [];
    if ([b, local, remote].every((a) => a.every(prim) && uniq(a.map(String)))) return mergeOrder(b, local, remote);
    const ids = (a: unknown[]) => a.map(idOf);
    if ([b, local, remote].every((a) => ids(a).every((x) => x !== undefined) && uniq(ids(a) as string[]))) {
      const byId = (a: unknown[]) => new Map(a.map((x) => [idOf(x)!, x]));
      const mb = byId(b), ml = byId(local), mr = byId(remote);
      return mergeOrder(b, local, remote, (x) => idOf(x)!).map((x) => { const id = idOf(x)!; return ml.has(id) && mr.has(id) ? merge3(mb.get(id), ml.get(id), mr.get(id)) : x; });
    }
  }
  return local;
}
