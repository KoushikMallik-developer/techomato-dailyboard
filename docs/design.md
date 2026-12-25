# DailyBoard design

## Goal
One app that replaces a pile of small apps: habits, tasks, calendar, alarms, money, goals, learning, projects, notes and more, shown as widgets on a customizable home screen. Android and web from one codebase. The phone holds the main copy of the data; a small server keeps the user's phones in step.

## Decisions
- Kotlin and Compose Multiplatform for Android and web.
- On-device storage first: SQLite on Android, localStorage on web. The app works fully offline.
- Optional account (Firebase Authentication, Spark plan) and sync through our own server: Go + PostgreSQL (+ Redis), REST, changes only, no WebSockets (agreed Dec 12, 2026). Server: techomato-dailyboard-api, hosted on Techomato Cloud.
- Look: Techomato brand. Black dark theme by default, "Orange" palette (#C8381F) by default. Four other palettes. System / light / dark.
- Everything is connected: a change in one widget shows up in the others (see "Links" below).

## Architecture
All in `shared/src/commonMain/kotlin/com/techomato/dailyboard/`.
- **Widgets** (`widgets/`, listed in `widgets/Registry.kt`): each has a title, icon, a home card and a page.
- **Store** (`app/AppStore.kt`): one `State` object. `update { }` copies it, applies the change, and the engine saves the changed records 300 ms later.
- **Sync** (`sync/`): the state is split into records, merged field by field when two devices changed the same one. Tested against a fake server in `shared/src/commonTest`.
- **Data rules** (`data/`): the model, forms, dates and reminder planning. A new list that should sync item by item goes in `Lists` in `sync/Records.kt`.
- **Theme** (`theme/`): palettes, light and dark. Do not hardcode colours or sizes.

## Links between widgets
- Bill paid creates a Money expense; un-paying or deleting it keeps both in sync.
- A task with "show on calendar" creates a calendar event, kept in sync both ways.
- Water target reached ticks the water habit.
- Reminder, target and due dates from notes, learning, projects, tasks, dates and the watchlist show on the Calendar and in Today's agenda.
- A project task can be copied to Personal tasks and stays in sync. A project can have linked notes.
- Calendar events alert 15 minutes before and at the start.

