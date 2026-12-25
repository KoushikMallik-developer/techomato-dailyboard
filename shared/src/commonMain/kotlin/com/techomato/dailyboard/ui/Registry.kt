package com.techomato.dailyboard.ui

/** What each widget is called. add: the form its Add button opens, as (type, ctx). */
class Widget(val key: String, val title: String, val blurb: String, val icon: String, val add: Pair<String, String>? = null)

val Widgets: Map<String, Widget> = listOf(
    Widget("habits", "Habits", "Streaks and 12-week history", "checkmark-circle-outline", "habit" to ""),
    Widget("personal", "Personal tasks", "Home and life admin", "person-outline", "task" to "personal"),
    Widget("office", "Office tasks", "Work to-dos", "briefcase-outline", "task" to "office"),
    Widget("calendar", "Calendar", "Events and agenda", "calendar-outline", "event" to ""),
    Widget("alarms", "Alarms", "Alarms and event alerts", "alarm-outline", "alarm" to ""),
    Widget("dates", "Yearly dates", "Birthdays and anniversaries", "gift-outline", "date" to ""),
    Widget("spend", "Money", "Spending, income, budget", "wallet-outline", "spend" to ""),
    Widget("goals", "Goals", "Targets with progress logs", "flag-outline", "goal" to ""),
    Widget("learn", "Learning", "Courses, books and study log", "book-outline", "learn" to ""),
    Widget("proj", "Projects", "Side projects with tasks", "rocket-outline", "proj" to ""),
    Widget("health", "Health", "Water, sleep, weight", "heart-outline"),
    Widget("journal", "Journal", "Daily notes and mood", "journal-outline", "journal" to ""),
    Widget("notes", "Notes", "Folders, checklists and reminders", "document-text-outline", "note" to ""),
    Widget("watch", "Watchlist", "Movies and series to watch", "film-outline", "watch" to ""),
    Widget("bills", "Bills", "Due dates and paid status", "receipt-outline", "bill" to ""),
    Widget("subs", "Subscriptions", "Renewals and yearly cost", "repeat-outline", "sub" to ""),
    Widget("docs", "Documents", "Insurance, licence, PUC, warranty expiry", "car-outline", "doc" to ""),
    Widget("trips", "Trips", "Dates, packing list and budget", "airplane-outline", "trip" to ""),
    Widget("meds", "Medicines", "Dose times and daily tick-off", "medkit-outline", "med" to ""),
    Widget("shop", "Shopping list", "Groceries and errands", "cart-outline"),
).associateBy { it.key }
