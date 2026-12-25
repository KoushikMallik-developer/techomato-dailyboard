// Sync engine: the phone keeps every record in local storage (SQLite on phones) as the main copy, sends its changes to the
// DailyBoard server item by item, and takes in other phones' changes. Pure (storage and server are passed in) so
// scripts/check-records.ts can run two phones against a fake server in Node.
import { load } from "../store/load";
import { seed } from "../store/seed";
import { State } from "../store/types";
import { Local, fromRecords, merge3, recKey, splitKey, stable, toRecords } from "./records";

/** One record on this phone. json null: deleted here, not yet confirmed. ver: the server version base is from (0: never on the server). */
export type Row = { k: string; json: string | null; ver: number; base: string | null; dirty: 0 | 1 };
type Live = Row & { rev: number }; // rev: bumped on every local change, so a reply for an older send cannot mark a newer edit as saved

export interface Storage {
  load(): Promise<{ rows: Row[]; kv: Record<string, string> }>;
  /** Saves rows, removes keys and sets (or, with null, deletes) settings, all at once. */
  write(rows: Row[], removed: string[], kv: Record<string, string | null>): Promise<void>;
  wipe(): Promise<void>;
}

export type Change = { col: string; id: string; data?: unknown; del?: boolean; base: number };
export type Remote = { col: string; id: string; ver: number; data?: unknown; del?: boolean };
export type Page = { changes: Remote[]; cursor: number; more: boolean; reset?: boolean };
export interface Server {
  pull(since: number, limit: number): Promise<Page>;
  push(device: string, changes: Change[]): Promise<{ applied: { col: string; id: string; ver: number }[]; conflicts: Remote[] }>;
}

/** Ids this phone hands out start at its own random block of a billion, so two phones never give two new items the same id. */
export const idBlock = (r = Math.random()) => (1 + Math.floor(r * 8e6)) * 1e9;

const toRow = (r: Live): Row => ({ k: r.k, json: r.json, ver: r.ver, base: r.base, dirty: r.dirty });
const localOf = (s: State): Local => ({ fired: s.fired, snz: s.snz, nid: s.nid });

export class Engine {
  private rows = new Map<string, Live>();
  private seen = new Map<string, string>(); // the records of the board as last saved or loaded: save() only writes what differs from it
  private kv: Record<string, string> = {};
  private queue: Promise<void> = Promise.resolve();
  private busy = false;

  private constructor(private store: Storage) {}

  /** Opens local storage and builds the board. legacy: the old single-blob save, imported once when storage is empty. */
  static async open(store: Storage, legacy?: () => Promise<string | null>): Promise<{ engine: Engine; state: State }> {
    const e = new Engine(store), { rows, kv } = await store.load();
    e.kv = kv;
    rows.forEach((r) => e.rows.set(r.k, { ...r, rev: 0 }));
    let state: State | null = null;
    if (!rows.length && !kv.migrated && legacy) {
      const raw = await legacy().catch(() => null);
      if (raw) try { state = load(raw); } catch { state = null; }
      e.setKv({ migrated: "1" });
    }
    if (!state) {
      let local: Partial<Local> = {};
      try { local = kv.local ? JSON.parse(kv.local) : {}; } catch { local = {}; }
      e.seen = e.liveMap();
      try { state = fromRecords(e.seen, local); } catch { state = null; }
    }
    state ??= seed();
    if (!kv.idbase) e.setKv({ idbase: String(idBlock()) });
    state.nid = Math.max(state.nid, Number(e.kv.idbase) || 0);
    e.save(state);
    return { engine: e, state };
  }

  private liveMap() { const m = new Map<string, string>(); this.rows.forEach((r) => { if (r.json !== null) m.set(r.k, r.json); }); return m; }

  get(k: string): string | undefined { return this.kv[k]; }
  setKv(kv: Record<string, string | null>) {
    Object.entries(kv).forEach(([k, v]) => { if (v === null) delete this.kv[k]; else this.kv[k] = v; });
    this.persist([], [], kv);
  }
  /** Changes not yet on the server. */
  pending(): number { let n = 0; this.rows.forEach((r) => { n += r.dirty; }); return n; }
  /** Resolves when everything so far is written to local storage. */
  flush(): Promise<void> { return this.queue; }

  private persist(rows: Live[], removed: string[], kv: Record<string, string | null>) {
    if (!rows.length && !removed.length && !Object.keys(kv).length) return;
    const snap = rows.map(toRow); // copies: the live rows keep changing while the write waits its turn
    this.queue = this.queue.then(() => this.store.write(snap, removed, kv)).catch(() => {}); // in order, one at a time
  }

  /** Records what changed on the board since the last save. Only the items that differ are written and marked for sending. */
  save(state: State) {
    const next = toRecords(state), changed: Live[] = [], removed: string[] = [];
    next.forEach((json, k) => {
      if (this.seen.get(k) === json) return;
      const r = this.rows.get(k) ?? { k, json: null, ver: 0, base: null, dirty: 0 as const, rev: 0 };
      if (r.json === json) return;
      const was = this.seen.get(k);
      // Another phone's change came in after the board was last built: merge this edit onto it instead of overwriting it.
      r.json = was !== undefined && r.json !== null && r.json !== was ? stable(merge3(JSON.parse(was), JSON.parse(json), JSON.parse(r.json))) : json;
      r.dirty = 1; r.rev++;
      this.rows.set(k, r); changed.push(r);
    });
    this.seen.forEach((_j, k) => {
      if (next.has(k)) return;
      const r = this.rows.get(k);
      if (!r || r.json === null) return;
      if (r.ver === 0) { this.rows.delete(k); removed.push(k); } // never reached the server: nothing to delete there
      else { r.json = null; r.dirty = 1; r.rev++; changed.push(r); }
    });
    this.seen = next;
    const local = stable(localOf(state)), kv: Record<string, string> = {};
    if (local !== this.kv.local) { kv.local = local; this.kv.local = local; }
    this.persist(changed, removed, kv);
  }

  /** Takes the board from the records after other phones' changes came in, keeping edits made meanwhile (current). */
  absorb(current: State): State {
    this.save(current); // edits made while syncing count as local changes
    const local = localOf(current), next = fromRecords(this.liveMap(), local) ?? seed();
    next.nid = Math.max(next.nid, current.nid);
    this.seen = this.liveMap();
    this.save(next); // tidy-ups the loader made (repeats rolled forward) are saved like edits
    return next;
  }

  /** Ties local data to the signed-in account. Another account's data is kept aside (kv "before") and the board starts empty:
   * returns that empty board. Data made before any sign-in joins the account as new items. */
  attach(uid: string, current: State): State | null {
    if (this.kv.owner === uid) return null;
    let fresh: State | null = null;
    if (this.kv.owner) {
      this.setKv({ before: JSON.stringify(current) });
      const gone = [...this.rows.keys()];
      this.rows.clear(); this.seen = new Map();
      this.persist([], gone, {});
      fresh = seed();
      fresh.nid = Math.max(fresh.nid, Number(this.kv.idbase) || 0);
    }
    const all: Live[] = [];
    this.rows.forEach((r) => { if (r.json === null) { this.rows.delete(r.k); return; } r.ver = 0; r.base = null; r.dirty = 1; r.rev++; all.push(r); });
    this.persist(all, [], {});
    this.setKv({ owner: uid, cursor: "0", fresh: "1" });
    if (fresh) this.save(fresh);
    return fresh;
  }

  /** Forgets everything on this phone (account deleted). */
  async wipe() {
    this.rows.clear(); this.seen = new Map();
    const keep = { idbase: this.kv.idbase, migrated: "1" };
    this.kv = { ...keep };
    await this.queue;
    await this.store.wipe();
    await this.store.write([], [], keep);
  }

  /** Sends local changes and takes in other phones' changes. Returns true when the board changed (call absorb). */
  async sync(server: Server, device: string): Promise<boolean> {
    if (this.busy) return false;
    this.busy = true;
    try {
      let changed = await this.pull(server);
      for (let round = 0; round < 5; round++) {
        const dirty = [...this.rows.values()].filter((r) => r.dirty);
        if (!dirty.length) break;
        let clashes = 0;
        for (let i = 0; i < dirty.length; i += 500) {
          const sent = new Map(dirty.slice(i, i + 500).map((r) => [r.k, { rev: r.rev, json: r.json, ver: r.ver }]));
          const res = await server.push(device, [...sent.entries()].map(([k, s]) => {
            const [col, id] = splitKey(k);
            return s.json === null ? { col, id, del: true, base: s.ver } : { col, id, data: JSON.parse(s.json), base: s.ver };
          }));
          const touched: Live[] = [], removed: string[] = [];
          for (const a of res.applied) {
            const k = recKey(a.col, a.id), s = sent.get(k), r = this.rows.get(k);
            if (!s) continue;
            if (!r) { // deleted here while it was being sent: delete it on the server too
              if (s.json !== null) { const t: Live = { k, json: null, ver: a.ver, base: null, dirty: 1, rev: 1 }; this.rows.set(k, t); touched.push(t); }
              continue;
            }
            if (r.rev === s.rev) {
              if (r.json === null) { this.rows.delete(k); removed.push(k); continue; }
              r.ver = a.ver; r.base = r.json; r.dirty = 0;
            } else { r.ver = a.ver; r.base = s.json; } // edited again meanwhile: still to send, now on top of what the server has
            touched.push(r);
          }
          for (const c of res.conflicts) { clashes++; if (this.apply(c, touched, removed)) changed = true; }
          this.persist(touched, removed, {});
        }
        if (!clashes) break;
      }
      return changed;
    } finally { this.busy = false; }
  }

  private async pull(server: Server): Promise<boolean> {
    let since = Number(this.kv.cursor || 0), changed = false, all: Set<string> | null = null;
    for (let page = 0; page < 1000; page++) {
      const p = await server.pull(since, 500);
      if (p.reset && !all) all = new Set();
      const touched: Live[] = [], removed: string[] = [];
      for (const c of p.changes) { all?.add(recKey(c.col, c.id)); if (this.apply(c, touched, removed)) changed = true; }
      since = p.cursor;
      this.kv.cursor = String(since);
      this.persist(touched, removed, { cursor: String(since) });
      if (!p.more) break;
    }
    if (all) { // the server had cleaned up deletes this phone never saw: whatever it no longer has is gone
      const touched: Live[] = [], removed: string[] = [];
      this.rows.forEach((r) => {
        if (all!.has(r.k)) return;
        if (!r.dirty) { this.rows.delete(r.k); removed.push(r.k); changed = true; }
        else if (r.json === null) { this.rows.delete(r.k); removed.push(r.k); }
        else { r.ver = 0; r.base = null; touched.push(r); } // edited here: send it as new
      });
      this.persist(touched, removed, {});
    }
    if (this.kv.fresh) this.setKv({ fresh: null });
    return changed;
  }

  /** Takes in one server record. Returns true when the board's content changed. */
  private apply(c: Remote, touched: Live[], removed: string[]): boolean {
    const k = recKey(c.col, c.id), r = this.rows.get(k), theirs = c.del ? null : stable(c.data);
    if (!r) {
      if (theirs === null) return false;
      const n: Live = { k, json: theirs, ver: c.ver, base: theirs, dirty: 0, rev: 0 };
      this.rows.set(k, n); touched.push(n);
      return true;
    }
    if (c.ver <= r.ver) return false; // already have this or newer
    if (!r.dirty) {
      if (theirs === null) { this.rows.delete(k); removed.push(k); return true; }
      const was = r.json;
      r.json = r.base = theirs; r.ver = c.ver; touched.push(r);
      return was !== theirs;
    }
    // Changed here and elsewhere.
    if (theirs === null) {
      if (r.json === null) { this.rows.delete(k); removed.push(k); return false; } // deleted on both
      r.ver = c.ver; r.base = null; touched.push(r); // deleted elsewhere, edited here: the edit wins and brings it back
      return false;
    }
    if (r.json === null) { r.json = r.base = theirs; r.ver = c.ver; r.dirty = 0; r.rev++; touched.push(r); return true; } // deleted here, edited elsewhere: keep their edit
    const col = splitKey(k)[0], base = r.base === null ? undefined : JSON.parse(r.base);
    const merged = base === undefined && this.kv.fresh && (col === "meta" || col === "order")
      ? theirs // a new phone's default settings never replace the account's
      : stable(merge3(base, JSON.parse(r.json), JSON.parse(theirs)));
    const was = r.json;
    r.json = merged; r.base = theirs; r.ver = c.ver; r.dirty = merged === theirs ? 0 : 1; r.rev++;
    touched.push(r);
    return merged !== was;
  }
}
