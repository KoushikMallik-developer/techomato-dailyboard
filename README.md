![DailyBoard: Plan. Track. Remember.](assets/banners/dailyboard/bold-type-1920x800.png)

# Techomato DailyBoard

A customizable "real life dashboard" for Android and the web. One home screen of widgets (habits, tasks, money, notes and more). Everything is stored on the device first (SQLite on Android, localStorage on web), so the app works offline. Sign in (Firebase Authentication) to sync with the DailyBoard server, [techomato-dailyboard-api](https://github.com/KoushikMallik-developer/techomato-dailyboard-api).

Built with Kotlin and Compose Multiplatform.

## Settings

Copy `.env.example` to `.env` and fill in the Firebase API key, the server address (`DAILYBOARD_API_URL`, https) and the web app's address (`DAILYBOARD_SITE_URL`, https). The same names work as environment variables on a build machine. They are public identifiers baked into the app, not secrets. Without a server address nothing syncs; without a Firebase key only debug builds open, with no sign-in; without a web address the Android app does not look for updates.

The server must include the `full=1` parameter on `GET /v1/sync`.

## Build and run

Needs JDK 17 or newer (Android Studio's is fine) and the Android SDK (`local.properties`: `sdk.dir=...`).

```bash
./gradlew :shared:jvmTest                        # tests
./gradlew :android:assembleDebug              # debug APK
./gradlew :web:wasmJsBrowserDevelopmentRun    # web, on localhost
./gradlew :web:wasmJsBrowserDistribution      # web files to host: web/build/dist/wasmJs/productionExecutable
```

## Release (Android)

An update installs over the earlier app only if it is signed with the **same key** and has a higher `versionCode`.

1. The earlier app was built with EAS, which holds its key. Download it at expo.dev: project `techomato/techomato-dailyboard` (id `216f1ca2-a52e-49db-b9c9-c1140a18f411`) > Credentials > Android.
2. Create `keystore.properties` in this folder (git-ignored): `storeFile`, `storePassword`, `keyAlias`, `keyPassword`.
3. Check `versionCode` in `android/build.gradle.kts` is higher than any build you have shipped, and raise it for each release.
4. `bash scripts/release.sh` builds the signed APK and the web app and puts the APK on the web app's download page (`/download/`). The Android app finds new versions there. For Play, `./gradlew :android:bundleRelease`. Without `keystore.properties` a release build is unsigned.

The whole first launch (server, web, Android) is in [docs/release.md](docs/release.md).

Google sign-in needs that key's SHA-1 registered in the Firebase console.

## Sync

- Each list item, setting and list order is its own record. A change is saved on the device at once and sent 2 seconds later; other devices' changes are pulled on sign-in, when the app comes back to the front and every minute while open.
- When two devices change the same item, the fields each changed are both kept; if both changed the same field, the one that saves last wins. An item edited on one device and deleted on another comes back.
- Each device (and each browser tab) hands out new ids from its own random block.
- Reminders and alarms are scheduled on the phone; there are no push notifications from the server.

## Layout

```
shared/     the app: screens, widgets, data rules, sync engine (commonMain) and its tests (commonTest)
android/    activity, SQLite storage, reminders, import of the earlier app's data
web/        browser storage, import of the earlier web app's data, the download page (resources/download)
docs/       design notes, brand, privacy policy, release guide
```
