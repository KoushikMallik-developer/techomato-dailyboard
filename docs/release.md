# Releasing DailyBoard

Three things go live: the **server** (the API), the **web app** with its **download page**, and the **Android app**. Do them in this order: the web and Android builds have the server's address built in, and the new app needs the new server.

## Once, before the first release

1. **Merge the server work.** The server changes (account deletion, rebuild after a long absence, the 20,000-item limit, push code removed) are on the branch `sync-account-deletion` in `techomato-dailyboard-api`. The app needs them (it sends `full=1`). Merge that branch into `master`; the server deploys from `master`.
2. **Get the Android signing key.** An update installs over an earlier app only with the same key. The earlier app's key is held by EAS: see *Release (Android)* in the README. Without it, phones that have the old app cannot update.
3. **Publish the privacy policy** (`docs/privacy-policy.md`) at a public web address. It is only a file in the repo until you do. Put the address in `DAILYBOARD_PRIVACY_URL`.

## 1. The server

Follow *Deploy on Techomato Cloud* in the server's README. In short:

- A managed PostgreSQL 17 database named `dailyboard`, and a managed Redis (Redis is optional with one server copy).
- An app from the git repository, branch `master`, runtime Dockerfile, health check path `/health`.
- Environment: `DATABASE_URL`, `REDIS_URL`, `FIREBASE_PROJECT_ID=techomato-dailyboard`. Optional: `CORS_ORIGINS` set to your web app's address, for example `https://dailyboard.techomato.com`.
- A domain with HTTPS, for example `https://dailyboard-api.techomato.com`. This is your **API address**.
- A daily backup of the database.

Check it: open `https://<api address>/health`. It must answer `{"ok":true}`. The tables are created on the first start.

## 2. Settings baked into the app

Copy `.env.example` to `.env` and fill in:

| Setting | Value |
| --- | --- |
| `DAILYBOARD_FIREBASE_API_KEY` | Firebase console > Project settings > Your apps > Web app > apiKey |
| `DAILYBOARD_GOOGLE_WEB_CLIENT_ID` | Firebase console > Authentication > Sign-in method > Google > Web client ID |
| `DAILYBOARD_API_URL` | the API address from step 1 |
| `DAILYBOARD_SITE_URL` | where the web app will live, for example `https://dailyboard.techomato.com` |
| `DAILYBOARD_PRIVACY_URL` | the public privacy policy page |

None of these is a secret. They are inside the app that people download.

## 3. Build everything

Needs JDK 17 or newer (Android Studio's is fine), the Android SDK and `keystore.properties` (see the README). On Windows use Git Bash.

```bash
bash scripts/release.sh
```

It builds the signed APK and the web app, and puts the APK and a small `latest.json` (the newest version number) into the web app's `download/` folder. It stops with a message when the signing key or one of `API_URL`, `SITE_URL` or `FIREBASE_API_KEY` is missing, so a release cannot go out without sync or sign-in by mistake.

The result is the folder `web/build/dist/wasmJs/productionExecutable`.

## 4. Host the web app

Upload that whole folder to any static host, at the address you chose as `DAILYBOARD_SITE_URL`. The host must use HTTPS and serve `.wasm` files (all the usual ones do). The biggest file is about 12 MB.

Example with Cloudflare Pages (it has a free plan; check its current limits for file size and traffic):

```bash
npx wrangler pages deploy web/build/dist/wasmJs/productionExecutable --project-name dailyboard
```

Then add your domain to that project in the Cloudflare dashboard. Netlify, GitHub Pages and others work the same way: upload the folder, add the domain.

Check it:

- `https://<site>/` opens the app and you can sign in.
- `https://<site>/download/` shows the version and a **Download the app** button.
- `https://<site>/download/latest.json` shows the version numbers. The host must not cache this file for long (the usual default is to check for a new copy each time). The app reads it to find updates.

## 5. Put the Android app in people's hands

**Direct download (what the update check is built for):** send people to `https://<site>/download/`. They download the APK, allow their browser to install apps, and install it. It goes over an earlier DailyBoard and keeps their data.

**Google Play:** build with `./gradlew :android:bundleRelease` and upload the `.aab`. Play expects updates to come through Play, so a Play build should not tell people to download an APK elsewhere. Build the Play version with the site address left empty: `DAILYBOARD_SITE_URL= ./gradlew :android:bundleRelease`. Then it has no update check.

## 6. The next release

1. Raise `versionCode` (a whole number, higher every time) and `versionName` in `android/build.gradle.kts`.
2. Deploy the server first if it changed.
3. `bash scripts/release.sh`, then upload the folder again (step 4).

The Android app asks `download/latest.json` when it opens or comes back to the front, at most every 12 hours, and from **Settings > App updates > Check for updates** at any time. When the number in that file is higher than the installed `versionCode`, Home shows an **Update available** card with a **Download** button that opens the download page. **Later** hides the card until the next automatic check.

## After the first release

- Sign in on the web and on a phone with the same account, add something on one and see it on the other.
- Install a second build with a higher `versionCode` and check that the phone shows the update card.
