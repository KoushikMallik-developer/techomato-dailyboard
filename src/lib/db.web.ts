// Local storage for the sync engine in a browser: AsyncStorage (localStorage). SQLite on the web needs extra server headers.
import AsyncStorage from "@react-native-async-storage/async-storage";
import type { Row, Storage } from "./sync";

const REC = "dailyboard:rec", KV = "dailyboard:kv";
let rows: Record<string, Row> | null = null, kvs: Record<string, string> = {};
const read = async () => {
  if (rows) return;
  const [r, k] = await Promise.all([AsyncStorage.getItem(REC), AsyncStorage.getItem(KV)]);
  rows = r ? JSON.parse(r) : {}; kvs = k ? JSON.parse(k) : {};
};

export const storage: Storage = {
  async load() { await read(); return { rows: Object.values(rows!).map((r) => ({ ...r })), kv: { ...kvs } }; },
  async write(list, removed, kv) {
    await read();
    list.forEach((r) => { rows![r.k] = { ...r }; });
    removed.forEach((k) => { delete rows![k]; });
    Object.entries(kv).forEach(([k, v]) => { if (v === null) delete kvs[k]; else kvs[k] = v; });
    await AsyncStorage.multiSet([[REC, JSON.stringify(rows)], [KV, JSON.stringify(kvs)]]);
  },
  async wipe() { rows = {}; kvs = {}; await AsyncStorage.multiRemove([REC, KV]); },
};
