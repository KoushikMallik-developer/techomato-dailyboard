// Run: npx tsx scripts/check-sync.ts
import assert from "node:assert/strict";
import { removeAccount, within } from "../src/lib/syncPlan";

const later = (ms: number, v = 1) => new Promise<number>((ok) => setTimeout(() => ok(v), ms));
(async () => {
  assert.equal(await within(later(5), 100), 1, "fast work passes through");
  await assert.rejects(within(later(100), 10), { code: "network" }, "slow work gives up as a network error");
  await assert.rejects(within(Promise.reject({ code: "x" }), 100), { code: "x" }, "real errors are kept");
  const log: string[] = [];
  await removeAccount(async () => { log.push("server"); }, async () => { log.push("login"); }, 50);
  assert.deepEqual(log, ["server", "login"], "server data goes first, then the login");
  log.length = 0;
  await assert.rejects(removeAccount(() => new Promise(() => {}), async () => { log.push("login"); }, 10), { code: "network" }, "offline server delete times out");
  await later(30);
  assert.deepEqual(log, [], "after a timeout the login stays");
  console.log("sync checks passed");
})();
