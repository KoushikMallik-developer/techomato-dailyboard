/** Rejects with a network error if p has not settled in ms, so a call that hangs on a bad connection is given up on. */
export const within = <T>(p: Promise<T>, ms: number): Promise<T> => new Promise<T>((ok, no) => { const t = setTimeout(() => no({ code: "network" }), ms); p.then((v) => { clearTimeout(t); ok(v); }, (e) => { clearTimeout(t); no(e); }); });

/** Deletes the server data, then the login. Only the first step is timed; after a timeout or error the login is never touched, so the account can still be deleted later. */
export async function removeAccount(backup: () => Promise<unknown>, login: () => Promise<unknown>, ms: number): Promise<void> {
  await within(backup(), ms);
  await login();
}
