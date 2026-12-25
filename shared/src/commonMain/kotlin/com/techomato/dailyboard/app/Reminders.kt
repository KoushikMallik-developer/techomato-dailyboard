package com.techomato.dailyboard.app

import com.techomato.dailyboard.data.Planned
import com.techomato.dailyboard.data.plan
import com.techomato.dailyboard.sync.Engine

/** The system's own reminders, which arrive while the app is closed. */
interface Reminders {
    /** Replaces what is scheduled with [list]. */
    fun schedule(list: List<Planned>)
    fun allowed(): Boolean
    /** Asks for notification permission. again = false: only if it has never been asked. */
    fun allow(again: Boolean = true)
    /** Android 14 and newer deny exact alarms by default; without them an alarm can arrive late. */
    fun exactAllowed(): Boolean
    fun askExact()
    /** Removes the notifications on screen, which also stops their tone. */
    fun silence()
    fun vibrate(on: Boolean)
}

/** The reminders for what is stored on this device, for planning with the app closed. Null when it cannot be read: leave things as they are. */
fun storedPlan(platform: Platform, apiKey: String = Config.FIREBASE_API_KEY): List<Planned>? {
    if (apiKey.isNotBlank() && Auth(platform, apiKey).session?.verified != true) return emptyList() // nothing shows for a signed-out account
    return runCatching { Engine.peek(platform.storage).plan() }.getOrNull()
}
