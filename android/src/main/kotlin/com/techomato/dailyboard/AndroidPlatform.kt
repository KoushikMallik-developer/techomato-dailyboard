package com.techomato.dailyboard

import android.app.Activity
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import com.techomato.dailyboard.data.fromKey
import com.techomato.dailyboard.data.monthNo
import com.techomato.dailyboard.data.now
import com.techomato.dailyboard.data.pad
import com.techomato.dailyboard.data.today
import android.content.ContentValues
import android.content.Context
import android.content.pm.ApplicationInfo
import android.provider.Settings
import android.text.format.DateFormat
import com.techomato.dailyboard.data.DeviceFormat
import java.text.SimpleDateFormat
import java.util.GregorianCalendar
import java.util.Locale
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.util.Log
import androidx.core.content.pm.PackageInfoCompat
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.techomato.dailyboard.app.AuthError
import com.techomato.dailyboard.app.Config
import com.techomato.dailyboard.app.HttpResponse
import com.techomato.dailyboard.app.Platform
import com.techomato.dailyboard.sync.Row
import com.techomato.dailyboard.sync.Storage
import java.io.IOException
import java.lang.ref.WeakReference
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The board in SQLite. One thread does all the work, so writes land in the order they were made. */
private class SqlStorage(private val context: Context) : Storage {
    private val io = Executors.newSingleThreadExecutor()
    private var failed: () -> Unit = {}
    override fun watchFailures(fail: () -> Unit) { failed = fail }
    private val helper = object : SQLiteOpenHelper(context, "board.db", null, 1) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL("CREATE TABLE records(k TEXT PRIMARY KEY, json TEXT, ver INTEGER NOT NULL, base TEXT, dirty INTEGER NOT NULL)")
            db.execSQL("CREATE TABLE kv(k TEXT PRIMARY KEY, v TEXT NOT NULL)")
            val (rows, kv) = readExpo(context) // an update over the Expo app
            db.put(rows, kv)
        }
        override fun onUpgrade(db: SQLiteDatabase, old: Int, new: Int) {}
    }

    override fun load(): Pair<List<Row>, Map<String, String>> = io.submit<Pair<List<Row>, Map<String, String>>> {
        val db = helper.writableDatabase
        val rows = db.rawQuery("SELECT k, json, ver, base, dirty FROM records", null).use { c ->
            buildList { while (c.moveToNext()) add(Row(c.getString(0), c.getString(1), c.getLong(2), c.getString(3), c.getInt(4) != 0)) }
        }
        val kv = db.rawQuery("SELECT k, v FROM kv", null).use { c -> buildMap { while (c.moveToNext()) put(c.getString(0), c.getString(1)) } }
        rows to kv
    }.get()

    /** Writes not yet on disk, held so a failed one is tried again with the next. Used on [io] only. */
    private val unsaved = ArrayList<(SQLiteDatabase) -> Unit>()

    private fun flush(report: Boolean = true): Boolean = try {
        val db = helper.writableDatabase
        db.beginTransaction()
        try { unsaved.forEach { it(db) }; db.setTransactionSuccessful() } finally { db.endTransaction() }
        unsaved.clear()
        true
    } catch (e: Exception) { Log.e("DailyBoard", "Could not save", e); if (report) failed(); false }

    private fun tx(f: (SQLiteDatabase) -> Unit) = io.execute { unsaved.add(f); flush() }

    override fun keep(key: String, value: String): Boolean = io.submit<Boolean> {
        unsaved.add { db -> db.put(emptyList(), mapOf(key to value)) }
        flush(report = false).also { if (!it) unsaved.removeAt(unsaved.lastIndex) }
    }.get()

    private fun SQLiteDatabase.put(rows: List<Row>, kv: Map<String, String?>) {
        rows.forEach { r ->
            insertWithOnConflict("records", null, ContentValues().apply {
                put("k", r.k); put("json", r.json); put("ver", r.ver); put("base", r.base); put("dirty", if (r.dirty) 1 else 0)
            }, SQLiteDatabase.CONFLICT_REPLACE)
        }
        kv.forEach { (k, v) ->
            if (v == null) delete("kv", "k = ?", arrayOf(k))
            else insertWithOnConflict("kv", null, ContentValues().apply { put("k", k); put("v", v) }, SQLiteDatabase.CONFLICT_REPLACE)
        }
    }

    override fun write(rows: List<Row>, removed: List<String>, kv: Map<String, String?>) = tx { db ->
        db.put(rows, kv)
        removed.forEach { db.delete("records", "k = ?", arrayOf(it)) }
    }

    override fun wipe() {
        tx { db -> db.delete("records", null, null); db.delete("kv", null, null); deleteExpo(context) }
    }
}

/** One per process: it outlives the activity, which Android rebuilds on rotation and theme changes. */
class AndroidPlatform(private val context: Context) : Platform {
    init {
        DeviceFormat.date = { d, skeleton ->
            val locale = Locale.getDefault()
            SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, skeleton), locale).format(GregorianCalendar(d.year, d.monthNo - 1, d.day).time)
        }
        DeviceFormat.time = { h, m -> DateFormat.getTimeFormat(context).format(GregorianCalendar(2000, 0, 1, h, m).time).replace('\u202f', ' ') } // the app's font lacks the narrow space
    }

    var activity = WeakReference<Activity>(null)
    private var foreground: (Boolean) -> Unit = {}
    fun onForeground(on: Boolean) = foreground(on)
    override fun watchForeground(on: (Boolean) -> Unit) { foreground = on }

    override val storage: Storage = SqlStorage(context)
    override val debug = context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
    override val version = PackageInfoCompat.getLongVersionCode(context.packageManager.getPackageInfo(context.packageName, 0)).toInt()

    override val calm get() = Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    override val reminders = AndroidReminders(context) { activity }

    private val prefs = context.getSharedPreferences("session", Context.MODE_PRIVATE).also { p ->
        // An update over the Expo app stays signed in, so reminders keep ringing. Looked for once: signing out must stick.
        if (p.getBoolean("old-read", false)) return@also
        if (!p.contains("session")) moveExpoSession(context) { p.edit().putString("session", it).commit() }
        p.edit().putBoolean("old-read", true).apply()
    }
    override fun secret(key: String): String? = prefs.getString(key, null)
    override fun setSecret(key: String, value: String?) = prefs.edit().putString(key, value).apply()

    override suspend fun http(method: String, url: String, headers: Map<String, String>, body: String?): HttpResponse = withContext(Dispatchers.IO) {
        var c: HttpURLConnection? = null
        try {
            c = URL(url).openConnection() as HttpURLConnection
            c.requestMethod = method
            c.connectTimeout = 15_000
            c.readTimeout = 15_000
            headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
            if (body != null) { c.doOutput = true; c.outputStream.use { it.write(body.toByteArray()) } }
            val status = c.responseCode
            val text = (if (status < 400) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            HttpResponse(status, text)
        } catch (e: IOException) {
            HttpResponse(0, "")
        } finally { c?.disconnect() }
    }

    override val picker: (Boolean, String, (String) -> Unit) -> Unit = pick@{ time, current, onPick ->
        val screen = activity.get() ?: return@pick
        if (time) {
            val set = Regex("\\d{2}:\\d{2}").matches(current)
            val now = now()
            val h = if (set) current.take(2).toInt() else now.hour
            val m = if (set) current.drop(3).toInt() else now.minute
            TimePickerDialog(screen, { _, hh, mm -> onPick(pad(hh) + ":" + pad(mm)) }, h, m, true).show()
        } else {
            val d = if (current.isEmpty()) today() else fromKey(current)
            DatePickerDialog(screen, { _, y, month, day -> onPick("$y-${pad(month + 1)}-${pad(day)}") }, d.year, d.monthNo - 1, d.day).show()
        }
    }

    override val google: (suspend () -> String?) = choose@{
        val screen = activity.get() ?: return@choose null
        try {
            val option = GetSignInWithGoogleOption.Builder(Config.GOOGLE_WEB_CLIENT_ID).build()
            val result = CredentialManager.create(screen).getCredential(screen, GetCredentialRequest.Builder().addCredentialOption(option).build())
            GoogleIdTokenCredential.createFrom(result.credential.data).idToken
        } catch (e: GetCredentialCancellationException) {
            null
        } catch (e: Exception) {
            Log.w("DailyBoard", "Google sign-in failed", e)
            throw AuthError("google")
        }
    }

    override suspend fun googleSignOut() = CredentialManager.create(context).clearCredentialState(ClearCredentialStateRequest())
}
