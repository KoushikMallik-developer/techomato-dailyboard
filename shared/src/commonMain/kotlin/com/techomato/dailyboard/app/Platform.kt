package com.techomato.dailyboard.app

import com.techomato.dailyboard.sync.Storage

/** status 0: the request never got an answer. */
data class HttpResponse(val status: Int, val body: String)

/** What Android and the browser each do their own way. */
interface Platform {
    /** A developer build. Only these may open without sign-in when the Firebase key is missing. */
    val debug: Boolean get() = false
    /** The system asks for less motion. */
    val calm: Boolean get() = false
    /** The installed app's build number. 0 where the app cannot be updated by download (the web): no update check. */
    val version: Int get() = 0

    val storage: Storage
    suspend fun http(method: String, url: String, headers: Map<String, String>, body: String?): HttpResponse
    /** The sign-in session. Kept apart from the board so wiping one leaves the other. */
    fun secret(key: String): String?
    fun setSecret(key: String, value: String?)
    /** Shows the Google account chooser and returns its ID token, or null when closed. Absent where Google sign-in is not offered. */
    val google: (suspend () -> String?)?
    suspend fun googleSignOut() {}
    /** Opens the system date or time picker. Absent on the web, where the field is typed. */
    val picker: ((time: Boolean, current: String, onPick: (String) -> Unit) -> Unit)? get() = null
    /** Absent in the browser, where nothing can arrive with the page closed. */
    val reminders: Reminders? get() = null
    /** True while the app is on screen; called on every change. */
    fun watchForeground(on: (Boolean) -> Unit)
}
