// Push notifications from the DailyBoard server. The phone schedules its own reminders (notify.ts); the server only sends the
// ones the phone has no room for (past its limit of 60) or that are further ahead, so they still arrive if the app is not opened.
import Constants from "expo-constants";
import { Platform } from "react-native";
import { State } from "../store/types";
import { Device, putReminders, registerDevice, removeDevice } from "./api";
import { serverPlan } from "./plan";

type Token = (refresh?: boolean) => Promise<string | null>;

/** A random id for this install, stored with the board. */
export const newDeviceId = () => Array.from({ length: 24 }, () => "abcdefghijklmnopqrstuvwxyz0123456789"[Math.floor(Math.random() * 36)]).join("");

/** This phone's push address: on Android the Firebase (FCM) token, which the server sends to directly; on iPhone an Expo push
 * token, which the server sends through Expo's push service. None in a browser, without permission, or when the build has no push setup. */
async function address(): Promise<Pick<Device, "platform" | "kind" | "token">> {
  if (Platform.OS === "web") return { platform: "web", kind: "none", token: "" };
  const platform = Platform.OS === "ios" ? "ios" : "android";
  try {
    const N = await import("expo-notifications");
    if (!(await N.getPermissionsAsync()).granted) return { platform, kind: "none", token: "" };
    if (platform === "android") {
      const t = await N.getDevicePushTokenAsync(); // needs google-services.json in the build
      return typeof t.data === "string" && t.data ? { platform, kind: "fcm", token: t.data } : { platform, kind: "none", token: "" };
    }
    const projectId = (Constants.expoConfig?.extra?.eas as { projectId?: string } | undefined)?.projectId ?? Constants.easConfig?.projectId;
    const t = await N.getExpoPushTokenAsync(projectId ? { projectId } : {});
    return { platform, kind: "expo", token: t.data };
  } catch { return { platform, kind: "none", token: "" }; } // Expo Go, no push setup in this build, or offline
}

let last = ""; // what was last sent, so an unchanged board sends nothing
/** Registers this phone and sends it the reminders it cannot hold itself. Safe to call often. */
export async function syncPush(token: Token, id: string, s: State): Promise<void> {
  const a = await address();
  const items = a.kind === "none" ? [] : serverPlan(s).map((o) => ({ at: +o.at, title: o.title.slice(0, 200) || "Reminder", body: o.body.slice(0, 500), loud: !!o.loud }));
  const key = JSON.stringify([id, a, items]);
  if (key === last) return;
  await registerDevice(token, { id, ...a });
  await putReminders(token, id, items);
  last = key;
}

/** Called on push token changes (they can rotate while the app runs). */
export async function watchPushToken(cb: () => void): Promise<() => void> {
  if (Platform.OS === "web") return () => {};
  const N = await import("expo-notifications");
  const sub = N.addPushTokenListener(() => { last = ""; cb(); });
  return () => sub.remove();
}

/** Stops pushes to this phone (sign-out). */
export async function forgetPush(token: Token, id: string) { last = ""; await removeDevice(token, id).catch(() => {}); }
