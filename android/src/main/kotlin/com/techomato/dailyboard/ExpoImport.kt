// What the earlier Expo app left on this phone. Read once, when the new database is made, and kept as a safety copy.
package com.techomato.dailyboard

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.util.Log
import com.techomato.dailyboard.app.expoSession
import com.techomato.dailyboard.sync.Row
import com.techomato.dailyboard.sync.blobRows
import java.io.File

private const val OLD = "techomato-lifeboard:v2"
private fun perItem(context: Context) = File(context.filesDir, "SQLite/dailyboard.db") // expo-sqlite
private fun singleBlob(context: Context) = context.getDatabasePath("RKStorage") // AsyncStorage

private fun <T> read(file: File, f: (SQLiteDatabase) -> T): T? {
    if (!file.exists()) return null
    // shortcut: a damaged old file is skipped (and left on disk), so the app still opens and saves.
    return try {
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READWRITE or SQLiteDatabase.NO_LOCALIZED_COLLATORS) { }.use(f) // the default error handler deletes the file
    } catch (e: Exception) { Log.e("DailyBoard", "Could not read the old save", e); null }
}

fun readExpo(context: Context): Pair<List<Row>, Map<String, String>> {
    val saved = read(perItem(context)) { db ->
        val rows = db.rawQuery("SELECT k, json, ver, base, dirty FROM rec", null).use { c ->
            buildList { while (c.moveToNext()) add(Row(c.getString(0), c.getString(1), c.getLong(2), c.getString(3), c.getInt(4) != 0)) }
        }
        rows to db.rawQuery("SELECT k, v FROM kv", null).use { c -> buildMap { while (c.moveToNext()) put(c.getString(0), c.getString(1)) } }
    }
    if (saved != null && (saved.first.isNotEmpty() || saved.second["migrated"] != null)) return saved
    // Never ran the per-item version: everything is still one piece of text.
    return read(singleBlob(context)) { db ->
        fun value(key: String) = db.rawQuery("SELECT value FROM catalystLocalStorage WHERE key = ?", arrayOf(key)).use { c -> if (c.moveToFirst()) c.getString(0) else null }
        val raw = value(OLD) ?: return@read null
        blobRows(raw) to (value("$OLD:uid")?.let { mapOf("owner" to it) } ?: emptyMap())
    } ?: (emptyList<Row>() to emptyMap())
}

/** Moves the old sign-in to [save]. The old copy goes only once it is saved, so signing out later leaves no key behind. */
fun moveExpoSession(context: Context, save: (String) -> Boolean) {
    read(singleBlob(context)) { db ->
        val key = "key LIKE 'firebase:authUser:%'"
        val old = db.rawQuery("SELECT value FROM catalystLocalStorage WHERE $key", null).use { c -> if (c.moveToFirst()) c.getString(0) else null }
        if (old?.let(::expoSession)?.let(save) == true) db.delete("catalystLocalStorage", key, null)
    }
}

/** For a deleted account: nothing of it may stay on the phone. */
fun deleteExpo(context: Context) {
    SQLiteDatabase.deleteDatabase(perItem(context))
    SQLiteDatabase.deleteDatabase(singleBlob(context))
}
