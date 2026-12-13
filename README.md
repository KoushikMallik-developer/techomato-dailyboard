![DailyBoard: Plan. Track. Remember.](assets/banners/dailyboard/bold-type-1920x800.png)

# Techomato DailyBoard

A customizable "real life dashboard" for Android, iOS and web. One home screen of widgets (habits, tasks, money, notes and more). Everything is stored on the device first (SQLite; localStorage on web), so the app works offline. Sign in (Firebase Authentication, free Spark plan) to sync with the DailyBoard server, [techomato-dailyboard-api](https://github.com/KoushikMallik-developer/techomato-dailyboard-api), and use the same board on every phone. Copy `.env.example` to `.env` and fill in your Firebase web app keys and the server address. Without the keys the app has no account and no server.

## Sync and push

- Each list item, setting and list order is its own record. A change is saved on the phone at once and sent to the server 2 seconds later, and the app pulls other phones' changes on sign-in, when it comes back to the front and every minute while open. Only changed items travel.
- When two phones change the same item, the fields each changed are both kept; if both changed the same field, the phone that saves last wins. An item edited on one phone and deleted on another comes back. See `src/lib/sync.ts` and `src/lib/records.ts`.
- Each phone hands out new ids from its own random block, so new items never clash.
- Alarms and reminders are still scheduled on the phone. The phone holds at most 60 one-time reminders, so it sends the rest (up to 120 days ahead) to the server, which delivers them as push notifications: Firebase Cloud Messaging on Android, Expo's push service on iPhone.

### Setup for sync

1. Deploy the server (see its README) and set `EXPO_PUBLIC_API_URL` to its address, for example `https://dailyboard-api.techomato.com`, in `.env` and in the EAS environment.
2. Android push: in the Firebase console add an Android app with package `com.techomato.dailyboard`, download `google-services.json`, and upload it to EAS as a file environment variable named `GOOGLE_SERVICES_JSON` (`app.config.js` picks it up; for local builds put the file in the project folder, it is git-ignored).
3. iPhone push: run `npx eas-cli@latest credentials` once for iOS and let it create the push notification key.
4. Server push needs a new build (`eas build`). Remote push does not work in Expo Go.

Built with Expo (SDK 58), React Native, TypeScript and Expo Router.

## Run it

```bash
npm install
npm start          # then press a for Android, i for iOS (macOS), w for web, or scan the QR code with Expo Go
```

```bash
npm run typecheck  # tsc --noEmit
npm test           # plan, repeat, calendar and sync checks (plain asserts, run with tsx)
npm run doctor     # expo-doctor
```

iOS builds do not need a Mac: use EAS (`npx eas-cli@latest build --platform ios`). Android: `npx eas-cli@latest build --platform android --profile preview` gives an APK. Bundle ids are `com.techomato.dailyboard` on both platforms.

## Layout

```
src/app/            Routes (Expo Router). (tabs)/ = Home, Widgets, Insights, Settings. w/[key].tsx renders any widget page. search.tsx = global search.
src/widgets/        One file per widget + registry.tsx (the list of all widgets)
src/store/          State shape (types.ts), sample data (seed.ts), the store and sync loop (store.tsx), screen state (ui.tsx)
src/theme/          Palettes (from the HTML preview), design tokens, ThemeProvider
src/components/     Shared UI (ui.tsx), form sheet engine (Sheet.tsx), charts, alarm ringing (AlarmEngine.tsx)
src/lib/            date.ts, logic.ts (all pure rules: streaks, bills, links, search, score), notify.ts (local notifications),
                    records.ts + sync.ts (sync engine), db.ts (SQLite), api.ts (server calls), push.ts (server push), cloud.ts (sign-in)
reference/          life-dashboard-preview.html: the approved HTML design to port from
docs/design.md     Architecture, data model and the widget porting plan
```

## Status

All 17 widgets, Home (life score, Today's agenda), Insights, global search, Settings (profile, currency, palettes, theme, widget order, backup and restore) and the cross-widget links from the HTML preview are ported. Alarms and event alerts ring in the app and are scheduled as local notifications on Android and iOS.

Known differences from the preview: dates and times use the system picker on phones (typed as YYYY-MM-DD and HH:MM on web, with Today / Tomorrow shortcuts). Alarms and event alerts use two custom tones (assets/sounds): an alarm ring for alarms and medicine doses, a short chime for everything else.

Not yet tested on a device or simulator (only the web build was clicked through). `tsc`, `expo lint`, `expo-doctor` and `expo export` for Android, iOS and web pass. `npm test` runs the assert-based checks in scripts/.
