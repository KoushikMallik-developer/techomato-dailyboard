// Checks for the record format and the sync engine: two phones against a fake server that follows the same rules as
// techomato-dailyboard-api (versions per account, a push needs the version it was based on, pull returns changes after a cursor).
import assert from "node:assert/strict";
import { fromRecords, merge3, mergeOrder, stable, toRecords } from "../src/lib/records";
import { Change, Engine, Page, Remote, Row, Server, Storage, idBlock } from "../src/lib/sync";
import { load } from "../src/store/load";
import { seed } from "../src/store/seed";
import { Note, State } from "../src/store/types";

// ---- records -------------------------------------------------------------

const note = (id: number, t: string, body = ""): Note => ({ id, t, body, items: [], lab: "", pin: 0, st: "on", rem: "", m: 1, tr: 0 });
const board = () => { const s = load(JSON.stringify(seed())); s.name = "Koushik"; s.notes = [note(5, "b"), note(3, "a")]; return s; };

{
  const s = board(), back = fromRecords(toRecords(s), { fired: s.fired, snz: s.snz, nid: s.nid })!;
  assert.equal(stable(back), stable(s), "board survives the trip through records");
  assert.deepEqual(back.notes.map((n) => n.id), [5, 3], "list order is kept");
  assert.ok(![...toRecords(s).keys()].some((k) => k === "meta/fired" || k === "meta/nid" || k === "meta/snz"), "phone-only fields are not synced");
  assert.equal(fromRecords(new Map(), {}), null, "no records, no board");
  const r = toRecords(s); r.set("notes/9", "{bad"); r.set("notes/7", stable(note(7, "lost place")));
  assert.deepEqual(fromRecords(r, {})!.notes.map((n) => n.id), [5, 3, 7], "broken record skipped, unplaced item goes last");
}
{
  assert.deepEqual(merge3({ t: "a", b: "x" }, { t: "A", b: "x" }, { t: "a", b: "X" }), { t: "A", b: "X" }, "different fields both kept");
  assert.deepEqual(merge3({ t: "a" }, { t: "L" }, { t: "R" }), { t: "L" }, "same field: this phone wins");
  assert.deepEqual(merge3(["a", "b"], ["a", "b", "c"], ["b", "d"]), ["b", "d", "c"], "lists of names merge as sets");
  assert.deepEqual(merge3({ w: { d1: 2 } }, { w: { d1: 2, d2: 1 } }, { w: { d1: 3 } }), { w: { d1: 3, d2: 1 } }, "nested maps merge");
  assert.deepEqual(merge3({ k: 1, z: 2 }, { k: 1 }, { k: 1, z: 2, y: 3 }), { k: 1, y: 3 }, "removal on one side, addition on the other");
  const items = [{ id: 1, x: 0 }, { id: 2, x: 0 }];
  assert.deepEqual(merge3(items, [{ id: 1, x: 1 }, { id: 2, x: 0 }], [{ id: 1, x: 0 }, { id: 2, x: 1 }, { id: 3, x: 0 }]), [{ id: 1, x: 1 }, { id: 2, x: 1 }, { id: 3, x: 0 }], "lists of items merge by id");
  assert.deepEqual(mergeOrder([1, 2, 3], [3, 2, 1], [1, 2, 4, 3]), [3, 2, 4, 1], "new remote item goes after its neighbour");
  const b = idBlock(0), b2 = idBlock(0.999999);
  assert.ok(b >= 1e9 && b2 <= 8e15 && Number.isSafeInteger(b2), "id blocks are safe integers");
}

// ---- fake server and storage ---------------------------------------------

class FakeServer {
  ver = 0; purged = 0; recs = new Map<string, Remote>();
  for(): Server {
    return {
      pull: async (since, limit): Promise<Page> => {
        let reset = false;
        if (since > 0 && since < this.purged) { reset = true; since = 0; }
        const all = [...this.recs.values()].filter((r) => r.ver > since && !(since === 0 && r.del)).sort((a, b) => a.ver - b.ver);
        const page = all.slice(0, limit);
        return { changes: page.map((r) => ({ ...r })), cursor: page.length ? page[page.length - 1].ver : since, more: all.length > limit, reset };
      },
      push: async (_device, changes: Change[]) => {
        const applied: { col: string; id: string; ver: number }[] = [], conflicts: Remote[] = [];
        for (const c of changes) {
          const k = c.col + "/" + c.id, old = this.recs.get(k);
          if (old && old.ver !== c.base) {
            if (!!old.del === !!c.del && (c.del || stable(old.data) === stable(c.data))) applied.push({ col: c.col, id: c.id, ver: old.ver });
            else conflicts.push({ ...old });
            continue;
          }
          this.ver++;
          this.recs.set(k, c.del ? { col: c.col, id: c.id, ver: this.ver, del: true } : { col: c.col, id: c.id, ver: this.ver, data: JSON.parse(JSON.stringify(c.data)) });
          applied.push({ col: c.col, id: c.id, ver: this.ver });
        }
        return { applied, conflicts };
      },
    };
  }
  /** Drops deletes, as the server's cleanup does after some months. */
  purge() { this.recs.forEach((r, k) => { if (r.del) { this.recs.delete(k); this.purged = Math.max(this.purged, r.ver); } }); }
}

class MemStore implements Storage {
  rows = new Map<string, Row>(); kv: Record<string, string> = {};
  async load() { return { rows: [...this.rows.values()].map((r) => ({ ...r })), kv: { ...this.kv } }; }
  async write(rows: Row[], removed: string[], kv: Record<string, string | null>) {
    rows.forEach((r) => this.rows.set(r.k, { ...r })); removed.forEach((k) => this.rows.delete(k));
    Object.entries(kv).forEach(([k, v]) => { if (v === null) delete this.kv[k]; else this.kv[k] = v; });
  }
  async wipe() { this.rows.clear(); this.kv = {}; }
}

class Phone {
  disk = new MemStore(); engine!: Engine; state!: State;
  constructor(public name: string, public server: FakeServer) {}
  async open(legacy?: string) { const o = await Engine.open(this.disk, legacy ? async () => legacy : undefined); this.engine = o.engine; this.state = o.state; return this; }
  edit(f: (s: State) => void) { const s = structuredClone(this.state); f(s); this.state = s; this.engine.save(s); }
  signIn(uid: string) { const fresh = this.engine.attach(uid, this.state); if (fresh) this.state = fresh; }
  async sync() { if (await this.engine.sync(this.server.for(), this.name)) this.state = this.engine.absorb(this.state); await this.engine.flush(); }
  async reopen() { await this.engine.flush(); const o = await Engine.open(this.disk); this.engine = o.engine; return o.state; }
  ids(list: "notes" = "notes") { return this.state[list].map((n) => n.id).sort((a, b) => a - b); }
  note(id: number) { return this.state.notes.find((n) => n.id === id); }
}

async function main() {
  const srv = new FakeServer();

  // A phone that used the app before signing in keeps its data, and it reaches the account.
  const old = board(); old.notes = [note(11, "from the old save")];
  const A = await new Phone("A", srv).open(JSON.stringify(old));
  assert.equal(A.note(11)?.t, "from the old save", "old single-blob save is imported");
  assert.ok(A.state.nid >= 1e9, "this phone hands out ids from its own block");
  A.signIn("u1");
  A.edit((s) => { s.notes.push(note(s.nid++, "first")); s.name = "Koushik M"; });
  await A.sync();
  assert.equal(A.engine.pending(), 0, "everything sent");

  // A second phone signs in: it gets the account's board, and its own default settings don't replace the account's.
  const B = await new Phone("B", srv).open();
  B.signIn("u1");
  await B.sync();
  assert.equal(B.state.name, "Koushik M", "account settings win over a new phone's defaults");
  assert.deepEqual(B.ids(), A.ids(), "second phone has the same notes");
  assert.notEqual(A.engine.get("idbase"), B.engine.get("idbase"), "phones use different id blocks");

  // Both phones edit the same note: different fields both survive; the same field goes to whoever saved last.
  const id = A.state.notes.find((n) => n.t === "first")!.id;
  A.edit((s) => { s.notes.find((n) => n.id === id)!.t = "title from A"; });
  B.edit((s) => { s.notes.find((n) => n.id === id)!.body = "body from B"; s.notes.push(note(s.nid++, "B's note")); });
  await A.sync(); await B.sync(); await A.sync();
  for (const P of [A, B]) {
    assert.equal(P.note(id)?.t, "title from A", P.name + " has A's title");
    assert.equal(P.note(id)?.body, "body from B", P.name + " has B's body");
  }
  assert.deepEqual(A.ids(), B.ids(), "both phones list the same notes");
  assert.equal(stable(toRecords(A.state)), stable(toRecords(B.state)), "both boards are the same");

  // Deleted on one phone while edited on the other: the edit wins.
  A.edit((s) => { s.notes = s.notes.filter((n) => n.id !== id); });
  B.edit((s) => { s.notes.find((n) => n.id === id)!.t = "still needed"; });
  await A.sync(); await B.sync(); await A.sync();
  assert.equal(A.note(id)?.t, "still needed", "edit brings a deleted note back");
  // A plain delete reaches the other phone.
  B.edit((s) => { s.notes = s.notes.filter((n) => n.id !== id); });
  await B.sync(); await A.sync();
  assert.equal(A.note(id), undefined, "delete reaches the other phone");

  // Edits made while a sync was running are kept and sent next time.
  B.edit((s) => { s.notes.push(note(s.nid++, "during")); });
  const p = B.engine.sync(srv.for(), "B");
  B.edit((s) => { s.notes.find((n) => n.t === "during")!.body = "typed meanwhile"; });
  if (await p) B.state = B.engine.absorb(B.state);
  await B.sync(); await A.sync();
  assert.equal(A.state.notes.find((n) => n.t === "during")?.body, "typed meanwhile", "edit made during a sync is not lost");

  // An edit saved just after another phone's change arrived, before the board was rebuilt, keeps both.
  const rid = A.state.notes.find((n) => n.t === "during")!.id;
  B.edit((s) => { s.notes.find((n) => n.id === rid)!.lab = "work"; }); await B.sync();
  const got = await A.engine.sync(srv.for(), "A");
  A.edit((s) => { s.notes.find((n) => n.id === rid)!.t = "renamed"; });
  if (got) A.state = A.engine.absorb(A.state);
  await A.sync(); await B.sync();
  for (const P of [A, B]) assert.deepEqual([P.note(rid)?.t, P.note(rid)?.lab], ["renamed", "work"], P.name + " has both edits");

  // The phone restarts: the board comes back from its own storage.
  const again = await A.reopen();
  assert.equal(stable(toRecords(again)), stable(toRecords(A.state)), "board rebuilt from storage after a restart");

  // The server cleaned up old deletes this phone never saw: it rebuilds from the server and keeps unsent edits.
  const C = await new Phone("C", srv).open(); C.signIn("u1"); await C.sync();
  A.edit((s) => { s.notes = s.notes.filter((n) => n.t !== "B's note"); });
  await A.sync();
  srv.purge();
  C.edit((s) => { s.notes.push(note(s.nid++, "offline note")); });
  await C.sync(); await A.sync();
  assert.ok(!C.state.notes.some((n) => n.t === "B's note"), "a delete the phone missed still applies after the cleanup");
  assert.ok(A.state.notes.some((n) => n.t === "offline note"), "unsent edit survives the rebuild");

  // Another account signs in on phone C: the old board is kept aside and the new account starts clean.
  C.signIn("u2");
  assert.equal(C.state.notes.length, 0, "other account starts with an empty board");
  assert.ok(JSON.parse(C.engine.get("before")!).notes.length > 0, "previous account's board kept aside");
  const srv2 = new FakeServer(); C.server = srv2;
  await C.sync();
  assert.equal(srv2.recs.size > 0 && ![...srv2.recs.values()].some((r) => r.col === "notes"), true, "nothing from the first account reaches the second");

  // Deleting the account wipes this phone.
  await C.engine.wipe();
  assert.equal(C.disk.rows.size, 0, "wipe clears local records");

  console.log("record and sync checks passed");
}
main().catch((e) => { console.error(e); process.exit(1); });
