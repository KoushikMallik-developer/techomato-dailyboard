import AsyncStorage from "@react-native-async-storage/async-storage";
import { AppState } from "react-native";
import { createContext, ReactNode, useCallback, useContext, useEffect, useRef, useState } from "react";
import { todayKey } from "../lib/date";
import { rollSubs } from "../lib/subs";
import { rollAlarms, rollEvents, taskOf } from "../lib/logic";
import { ApiError, apiOn, server } from "../lib/api";
import { checkVerified, cloudOn, getToken, onSignOut, watchUser } from "../lib/cloud";
import { storage } from "../lib/db";
import { forgetPush, newDeviceId, syncPush, watchPushToken } from "../lib/push";
import { Engine } from "../lib/sync";
import { load } from "./load";
import { seed } from "./seed";
import { State } from "./types";

/** Where the app kept everything before it moved to per-item storage. Read once, then left as it is as a safety copy. */
const OLD = "techomato-lifeboard:v2";
const legacy = async () => {
  const raw = await AsyncStorage.getItem(OLD);
  if (raw) try { load(raw); } catch { await AsyncStorage.setItem(OLD + ":corrupt", raw).catch(() => {}); } // keep what could not be read
  return raw;
};

/** A line for the account card when syncing failed. Your data is always safe on the phone. */
function syncError(e: unknown): string {
  if (e instanceof ApiError) {
    if (e.status === 0) return "Offline. Your changes are saved on this phone and will sync when you are back online.";
    if (e.status === 401) return "Could not confirm your sign-in. Sign out and sign in again to sync.";
    if (e.status === 429) return "Syncing paused for a minute. Your data is safe on this phone.";
    return `Could not sync (${e.code}). Your data is safe on this phone; it will try again.`;
  }
  return "Could not sync. Your data is safe on this phone; it will try again.";
}

type Account = { email: string | null; signedIn: boolean; verified: boolean; known: boolean; sync: string; recheck: () => Promise<boolean> }; // known: the sign-in state has been read from the device
type Ctx = { state: State; update: (fn: (s: State) => void) => void; reset: (forget?: boolean) => Promise<void>; account: Account };
const StoreCtx = createContext<Ctx | null>(null);

export function StoreProvider({ children }: { children: ReactNode }) {
  const [state, setState] = useState<State | null>(null);
  const cur = useRef<State | null>(null); // the newest state: update() runs on it at once, so callers can read an id it made right after the call
  const eng = useRef<Engine | null>(null), readFailed = useRef(false);
  const put = useCallback((s: State) => { cur.current = s; setState(s); }, []);
  const saveTimer = useRef<ReturnType<typeof setTimeout> | null>(null), syncTimer = useRef<ReturnType<typeof setTimeout> | null>(null);
  const [user, setUser] = useState<{ uid: string; email: string | null; verified: boolean } | null>(null), [sync, setSync] = useState(""), [known, setKnown] = useState(false);
  const userRef = useRef(user);
  useEffect(() => { userRef.current = user; }, [user]); // before the sign-in effect below, which reads it
  const attached = useRef(""), syncing = useRef(false), again = useRef(false);

  // The board lives in local storage (SQLite on phones) as separate items. It loads before anything shows.
  useEffect(() => {
    Engine.open(storage, legacy).then(async ({ engine, state: s }) => {
      if (!engine.get("ownerChecked")) { // whose account the old save belonged to, so it never moves into someone else's
        const o = await AsyncStorage.getItem(OLD + ":uid").catch(() => null);
        engine.setKv({ ownerChecked: "1", ...(o && !engine.get("owner") ? { owner: o } : {}) });
      }
      if (!engine.get("device")) engine.setKv({ device: newDeviceId() });
      eng.current = engine; put(s);
    }, () => { readFailed.current = true; put(seed()); }); // a failed read must not be saved over the real data
  }, [put]);

  const saveNow = useCallback(() => { if (eng.current && cur.current && !readFailed.current) eng.current.save(cur.current); }, []);

  /** Sends changes to the server and takes in other phones' changes. One run at a time; a call during a run queues one more. */
  const runSync = useCallback(async () => {
    const e = eng.current, u = userRef.current;
    if (!e || !apiOn || !u?.verified || attached.current !== u.uid || readFailed.current) return;
    if (syncing.current) { again.current = true; return; }
    syncing.current = true;
    const device = e.get("device")!;
    try {
      do {
        again.current = false;
        saveNow();
        if (await e.sync(server(getToken), device) && cur.current) put(e.absorb(cur.current));
      } while (again.current);
      setSync(e.pending() ? "Saving." : "Synced.");
      if (cur.current) syncPush(getToken, device, cur.current).catch(() => {}); // reminders the phone cannot hold itself
    } catch (err) { setSync(syncError(err)); } finally { syncing.current = false; }
  }, [put, saveNow]);
  const kick = useCallback((ms: number) => { if (syncTimer.current) clearTimeout(syncTimer.current); syncTimer.current = setTimeout(() => { runSync(); }, ms); }, [runSync]);

  // Each change is written to the phone 300 ms after the last edit, and sent to the server 2 s after that.
  useEffect(() => {
    if (!state || readFailed.current) return;
    if (saveTimer.current) clearTimeout(saveTimer.current);
    saveTimer.current = setTimeout(() => { saveNow(); if (eng.current?.pending()) kick(2000); }, 300);
  }, [state, saveNow, kick]);

  const update = useCallback((fn: (s: State) => void) => {
    const prev = cur.current;
    if (!prev) return;
    const next = JSON.parse(JSON.stringify(prev)) as State; // small data, so a plain deep copy is enough
    fn(next);
    rollEvents(next);
    rollSubs(next);
    rollAlarms(next);
    next.events = next.events.filter((e) => !e.tid || taskOf(next, e)); // a deleted task takes its calendar event with it
    put(next);
  }, [put]);

  useEffect(() => {
    const sub = AppState.addEventListener("change", (st) => {
      if (st === "active") { update(() => {}); kick(0); } // new day while away: redraw and roll repeats forward; then fetch other phones' changes
      else setTimeout(saveNow, 0); // do not wait for the 300 ms delay; one tick later, so a note flushed by this same event is included
    });
    let day = todayKey();
    const id = setInterval(() => { if (todayKey() !== day) { day = todayKey(); update(() => {}); } }, 30000); // midnight while the app is open
    const pull = setInterval(() => { if (AppState.currentState === "active") runSync(); }, 60000); // other phones' changes while the app stays open
    return () => { sub.remove(); clearInterval(id); clearInterval(pull); };
  }, [update, kick, saveNow, runSync]);

  /** Empties the board. forget: the account was deleted, so nothing of it may stay on the phone. Otherwise the old board is kept as a safety copy, and the
   * deletions reach the account's other phones on the next sync. */
  const reset = useCallback(async (forget?: boolean) => {
    const e = eng.current, fresh = seed();
    fresh.nid = Math.max(fresh.nid, cur.current?.nid ?? 0, Number(e?.get("idbase")) || 0);
    if (forget) {
      attached.current = "";
      await e?.wipe();
      await AsyncStorage.multiRemove([OLD, OLD + ":uid", OLD + ":ts", OLD + ":before", OLD + ":corrupt"]).catch(() => {});
      eng.current?.setKv({ ownerChecked: "1", device: newDeviceId() });
    } else if (e && cur.current && !readFailed.current) e.setKv({ before: JSON.stringify(cur.current) });
    put(fresh);
  }, [put]);

  // Sign-in: Firebase. The local board is tied to the account the first time, then kept in step with the server.
  useEffect(() => watchUser((u) => { setKnown(true); setUser(u ? { uid: u.uid, email: u.email, verified: u.emailVerified } : null); setSync(""); }), []);
  useEffect(() => { onSignOut(async () => { attached.current = ""; const d = eng.current?.get("device"); if (d) await forgetPush(getToken, d); }); return () => onSignOut(null); }, []);
  const ready = !!state;
  const recheck = useCallback(async () => { const ok = await checkVerified(); if (ok) setUser((u) => (u ? { ...u, verified: true } : u)); return ok; }, []);
  useEffect(() => {
    const e = eng.current;
    if (!user?.verified || !ready || !e || readFailed.current) return; // the server only accepts a confirmed email
    if (!apiOn) { setSync("Sync is off in this build (no server address). Your data is saved on this phone."); return; }
    saveNow();
    const fresh = cur.current ? e.attach(user.uid, cur.current) : null;
    if (fresh) { put(fresh); setSync("This phone had another account's data. It is kept aside on this phone, and your account's data is loading."); }
    else setSync("Syncing.");
    attached.current = user.uid;
    runSync();
    let stop = () => {};
    watchPushToken(() => { runSync(); }).then((f) => { stop = f; }, () => {});
    return () => stop();
  }, [user, ready, put, saveNow, runSync]);

  if (!state) return null; // the splash screen stays up until storage has been read
  return <StoreCtx.Provider value={{ state, update, reset, account: { email: user?.email ?? null, signedIn: !!user, verified: !!user?.verified, known: known || !cloudOn, sync: cloudOn ? sync : "", recheck } }}>{children}</StoreCtx.Provider>;
}

export function useStore(): Ctx {
  const c = useContext(StoreCtx);
  if (!c) throw new Error("useStore must be used inside StoreProvider");
  return c;
}
