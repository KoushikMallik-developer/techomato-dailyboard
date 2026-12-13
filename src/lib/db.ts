// Local storage for the sync engine on phones: SQLite, the main copy of the board. (db.web.ts is the browser version.)
import * as SQLite from "expo-sqlite";
import type { Row, Storage } from "./sync";

let opening: Promise<SQLite.SQLiteDatabase> | null = null;
const db = () => (opening ??= SQLite.openDatabaseAsync("dailyboard.db").then(async (d) => {
  await d.execAsync(`PRAGMA journal_mode = WAL;
    CREATE TABLE IF NOT EXISTS rec (k TEXT PRIMARY KEY NOT NULL, json TEXT, ver INTEGER NOT NULL, base TEXT, dirty INTEGER NOT NULL);
    CREATE TABLE IF NOT EXISTS kv (k TEXT PRIMARY KEY NOT NULL, v TEXT NOT NULL);`);
  return d;
}));

export const storage: Storage = {
  async load() {
    const d = await db();
    const rows = await d.getAllAsync<Row>("SELECT k, json, ver, base, dirty FROM rec");
    const kv: Record<string, string> = {};
    (await d.getAllAsync<{ k: string; v: string }>("SELECT k, v FROM kv")).forEach((r) => { kv[r.k] = r.v; });
    return { rows: rows.map((r) => ({ ...r, dirty: r.dirty ? 1 : 0 })), kv };
  },
  async write(rows, removed, kv) {
    const d = await db();
    await d.withTransactionAsync(async () => { // all or nothing, so a crash never leaves half a save
      for (const r of rows) await d.runAsync("INSERT OR REPLACE INTO rec (k, json, ver, base, dirty) VALUES (?, ?, ?, ?, ?)", [r.k, r.json, r.ver, r.base, r.dirty]);
      for (const k of removed) await d.runAsync("DELETE FROM rec WHERE k = ?", [k]);
      for (const [k, v] of Object.entries(kv)) {
        if (v === null) await d.runAsync("DELETE FROM kv WHERE k = ?", [k]);
        else await d.runAsync("INSERT OR REPLACE INTO kv (k, v) VALUES (?, ?)", [k, v]);
      }
    });
  },
  async wipe() { const d = await db(); await d.execAsync("DELETE FROM rec; DELETE FROM kv;"); },
};
