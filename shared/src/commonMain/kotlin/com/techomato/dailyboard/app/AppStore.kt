// The app's one store: the board, saving it, signing in and keeping it in step with the server.
package com.techomato.dailyboard.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.neverEqualPolicy
import androidx.compose.runtime.setValue
import com.techomato.dailyboard.data.*
import com.techomato.dailyboard.sync.Engine
import com.techomato.dailyboard.sync.NotKept
import kotlin.random.Random
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun newDeviceId() = (1..24).map { "abcdefghijklmnopqrstuvwxyz0123456789"[Random.nextInt(36)] }.joinToString("")

private fun syncError(e: Throwable): String = when {
    (e as? ApiError)?.status == 0 || (e as? AuthError)?.code == "network" -> "Offline. Your changes are saved on this device and will sync when you are back online."
    e !is ApiError -> "Could not sync. Your data is safe on this device; it will try again."
    e.status == 401 -> "Could not confirm your sign-in. Sign out and sign in again to sync."
    e.status == 429 -> "Syncing paused for a minute. Your data is safe on this device."
    e.code == "too_many_items" -> "Your account has reached its item limit. New items stay on this device only; changes to older items still sync."
    else -> "Could not sync (${e.code}). Your data is safe on this device; it will try again."
}

/** scope must run on one thread (the main thread in the app): the engine is not safe to share. */
class AppStore(
    private val platform: Platform,
    private val scope: CoroutineScope,
    apiKey: String = Config.FIREBASE_API_KEY,
    apiUrl: String = Config.API_URL,
    siteUrl: String = Config.SITE_URL,
    private val io: CoroutineDispatcher = Dispatchers.Default,
) {
    val picker = platform.picker
    val debug = platform.debug
    val calm get() = platform.calm
    val reminders = platform.reminders
    private var planned: List<Planned>? = null
    val auth = Auth(platform, apiKey)
    private val api = Api(platform, apiUrl)
    val google = platform.google.takeIf { Config.GOOGLE_WEB_CLIENT_ID.isNotBlank() }

    private val site = siteUrl.trimEnd('/')
    /** Only the Android app looks for updates, and only when the build knows the web address that serves them. */
    val updatesOn = platform.version > 0 && site.isNotEmpty()
    /** The page on the web app where the newest Android build is downloaded. */
    val downloadUrl = "$site/download/"
    /** A newer Android build, once a check has found one and the person has not put it off. */
    var newBuild by mutableStateOf<Update?>(null)
        private set
    /** What the Settings button found last. */
    var updateStatus by mutableStateOf("")
        private set

    /** Null until local storage has been read. */
    var state by mutableStateOf<State?>(null, neverEqualPolicy())
        private set
    /** A line for the account card. */
    var sync by mutableStateOf("")
        private set
    /** Set when the board could not be read or saved; shown over every screen until tapped. */
    var problem by mutableStateOf("")

    /** Work an open screen holds back (note typing), run before the app leaves the screen. */
    val beforeLeave = mutableSetOf<() -> Unit>()
    private var engine: Engine? = null // stays null when storage could not be read, so nothing is saved over it
    private var attached = ""
    private var foreground = true
    private var saveJob: Job? = null
    private var syncJob: Job? = null
    private var syncing = false
    private var again = false

    init {
        scope.launch {
            platform.storage.watchFailures { scope.launch { problem = "Your latest changes are not saved yet. Keep the app open and copy anything important: it tries again at your next change." } }
            val opened = runCatching { withContext(io) { Engine.open(platform.storage) } }.getOrNull()
            if (opened == null) {
                state = State()
                problem = "Could not read your saved data. Nothing you change now will be saved. Restart the app to try again."
            }
            else {
                engine = opened.first
                if (opened.first.get("device") == null) opened.first.setKv(mapOf("device" to newDeviceId()))
                state = opened.second
            }
            auth.onChange = ::onUser
            onUser()
            checkUpdate()
            platform.watchForeground { on ->
                foreground = on
                if (on) { update {}; remind(force = true); kick(0); checkUpdate() } // a new day while away, or a permission changed: roll repeats forward, plan again, fetch
                else { beforeLeave.toList().forEach { it() }; saveNow() } // not after the 300 ms delay: the app may be stopped
            }
            var day = todayKey()
            var ticks = 0
            while (isActive) {
                delay(30_000)
                if (todayKey() != day) { day = todayKey(); update {} } // midnight while the app is open
                if (++ticks % 2 == 0 && foreground) runSync() // other devices' changes while the app stays open
            }
        }
    }

    /** Asks the web site for the newest Android build. Automatic checks run at most every 12 hours and stay quiet when they fail; [manual] always asks and says what it found. */
    fun checkUpdate(manual: Boolean = false) {
        val e = engine ?: return
        if (!updatesOn || !manual && nowMillis() - (e.get("updchk")?.toLongOrNull() ?: 0) < 12 * 3_600_000) return
        scope.launch {
            if (manual) updateStatus = "Checking…"
            val reply = runCatching { platform.http("GET", downloadUrl + "latest.json", emptyMap(), null) }.getOrNull()
            val found = reply?.takeIf { it.status in 200..299 }?.let { runCatching { newerBuild(it.body, platform.version) } }
            if (found == null || found.isFailure) {
                if (manual) updateStatus = "Could not check for updates. Try again later."
                return@launch
            }
            e.setKv(mapOf("updchk" to nowMillis().toString()))
            newBuild = found.getOrNull()
            if (manual) updateStatus = if (newBuild == null) "You have the latest version." else ""
        }
    }

    /** "Later": the card goes away. The next automatic check, at least 12 hours on, or the Settings button shows it again. */
    fun laterUpdate() { newBuild = null }

    /** Runs fn on a copy of the newest board, so callers can read an id it made right after the call. */
    fun update(fn: State.() -> Unit) {
        val next = (state ?: return).deepCopy()
        next.fn()
        next.rollEvents()
        next.rollSubs()
        next.rollAlarms()
        next.events.removeAll { it.tid != null && next.taskOf(it) == null } // a deleted task takes its calendar event with it
        put(next)
    }

    private fun put(next: State) {
        state = next
        saveJob?.cancel()
        saveJob = scope.launch {
            delay(300)
            saveNow()
            if ((engine?.pending() ?: 0) > 0) kick(2000)
        }
    }

    fun saveNow() { val s = state ?: return; engine?.save(s); remind() }

    /** Keeps the system's reminders in step with the board. Unchanged plans are not sent again unless [force]d. */
    private fun remind(force: Boolean = false) {
        val r = reminders ?: return
        val s = state ?: return
        if (engine == null) return // unreadable storage: keep what is scheduled
        val list = if (auth.on && auth.session?.verified != true) emptyList() else s.plan()
        if (!force && list == planned) return
        planned = list
        r.schedule(list)
    }

    private fun kick(ms: Long) {
        syncJob?.cancel()
        syncJob = scope.launch { delay(ms); scope.launch { runSync() } } // the run itself must outlive the next kick
    }

    /** Ties the local board to the signed-in account, then keeps it in step. */
    private fun onUser() {
        remind()
        val u = auth.session
        if (u == null) { attached = ""; sync = ""; return }
        val e = engine ?: return
        if (!u.verified || attached == u.uid) return // the server only accepts a confirmed email
        saveNow()
        val fresh = try {
            e.attach(u.uid, state ?: return, restore = !api.on) // also with sync off: the next account must not see this board
        } catch (_: NotKept) {
            problem = "Could not keep a copy of the other account's data, so you were signed out. Nothing was removed."
            scope.launch { signOut() }
            return
        }
        if (fresh != null) put(fresh)
        attached = u.uid
        sync = when {
            !api.on -> "Sync is off in this build (no server address). Your data is saved on this device."
            fresh != null -> "This device had another account's data. It is kept aside here, and your account's data is loading."
            else -> "Syncing."
        }
        scope.launch { runSync() }
    }

    /** Sends changes and takes in other devices' changes. One run at a time; a call during a run queues one more. */
    private suspend fun runSync() {
        val e = engine ?: return
        val u = auth.session ?: return
        if (!api.on || !u.verified || attached != u.uid) return
        if (syncing) { again = true; return }
        syncing = true
        try {
            do {
                again = false
                saveNow()
                val uid = attached
                val server = api.sync(uid, { auth.session?.uid }, { auth.token(it) })
                if (e.sync(server, e.get("device")!!)) takeIn(e)
            } while (again)
            sync = if (e.pending() > 0) "Saving." else "Synced."
        } catch (error: Exception) {
            if (error is kotlinx.coroutines.CancellationException) throw error
            if (auth.session?.uid == u.uid) {
                takeIn(e) // show whatever did arrive before the failure
                sync = syncError(error)
            }
        } finally { syncing = false }
    }

    /** Shows what other devices changed. Typing still waiting is saved first, so it is merged rather than lost or written over theirs. */
    private fun takeIn(e: Engine) {
        beforeLeave.toList().forEach { it() }
        state?.let { state = e.absorb(it); remind() }
    }

    suspend fun signOut() {
        attached = ""
        auth.signOut()
    }

    /** Empties the board. forget: the account was deleted, so nothing of it may stay on the device. Otherwise the old board is kept
     * as a safety copy, and the deletions reach the account's other devices on the next sync. */
    fun reset(forget: Boolean = false) {
        val e = engine
        val fresh = State()
        fresh.nid = maxOf(fresh.nid, state?.nid ?: 0, e?.get("idbase")?.toLongOrNull() ?: 0)
        if (forget) {
            attached = ""
            e?.wipe()
            e?.setKv(mapOf("device" to newDeviceId()))
        } else if (e != null && !e.keep("before", state?.encode() ?: return)) {
            problem = "Could not keep a safety copy, so nothing was erased."
            return
        }
        put(fresh)
    }

    /** Deletes everything on the server, then the login, then what is on this device. */
    suspend fun deleteAccount() {
        if (auth.session == null) return
        if (!auth.recentSignIn) throw AuthError("CREDENTIAL_TOO_OLD_LOGIN_AGAIN")
        val token = auth.token() ?: return
        attached = "" // so a sync cannot put data back on the server
        try {
            if (api.on) {
                api.deleteAccount { refresh -> auth.token(refresh) }
                engine?.unsend() // the server's copy is gone: unless the rest succeeds too, this one must go up again
            }
            auth.deleteLogin(token)
        } catch (error: Exception) {
            onUser() // the login stays, so the account can be deleted later
            throw error
        }
        reset(forget = true)
    }
}
