@file:OptIn(ExperimentalWasmJsInterop::class)

import com.techomato.dailyboard.app.HttpResponse
import com.techomato.dailyboard.app.Platform
import com.techomato.dailyboard.data.AppJson
import com.techomato.dailyboard.sync.OldWebKeys
import com.techomato.dailyboard.sync.oldWebData
import com.techomato.dailyboard.sync.rowOf
import com.techomato.dailyboard.sync.Row
import com.techomato.dailyboard.sync.Storage
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

private fun read(k: String): String? = js("localStorage.getItem(k)")
private fun store(k: String, v: String): Unit = js("localStorage.setItem(k, v)")
private fun drop(k: String): Unit = js("localStorage.removeItem(k)")
private fun host(): String = js("location.hostname")
private fun lessMotion(): Boolean = js("matchMedia('(prefers-reduced-motion: reduce)').matches")
private fun size(): Int = js("localStorage.length")
private fun keyAt(i: Int): String? = js("localStorage.key(i)")
private fun send(method: String, url: String, headers: String, body: String?, done: (Int, String) -> Unit): Unit = js(
    """{ fetch(url, { method: method, headers: JSON.parse(headers), body: body ?? undefined, signal: AbortSignal.timeout(15000) })
        .then(r => r.text().then(t => done(r.status, t))).catch(() => done(0, '')); }"""
)
private fun visibility(on: (Boolean) -> Unit): Unit = js("document.addEventListener('visibilitychange', () => on(!document.hidden))")
private fun warn(message: String): Unit = js("console.error(message)")
private fun restart(): Unit = js("location.reload()")
/** Another tab signed out or into a different account: this one starts again rather than keep showing the old board. */
private fun followAccount(key: String): Unit = js(
    """{ const uid = v => { try { return JSON.parse(v).uid; } catch (e) { return null; } };
        addEventListener('storage', e => { if (e.key === key && uid(e.oldValue) !== uid(e.newValue)) location.reload(); }); }"""
)

private const val ROW = "db:row:"
private const val KV = "db:kv:"

/** shortcut: localStorage holds about 5 MB and two open tabs do not see each other's edits until they sync; move to IndexedDB if either bites. */
private class LocalStorage : Storage {
    override val sharedByTabs get() = true
    private var failed: () -> Unit = {}
    override fun watchFailures(fail: () -> Unit) { failed = fail }
    override fun stored(key: String) = read(KV + key)
    override fun reload() = restart()

    /** Key to value (null: remove), held until it really is stored, so a failed write is tried again with the next one. */
    private val unsaved = LinkedHashMap<String, String?>()
    private fun queue(key: String, value: String?) { unsaved.remove(key); unsaved[key] = value }
    private fun flush(report: Boolean = true): Boolean = try {
        unsaved.filterValues { it == null }.keys.toList().forEach { drop(it); unsaved.remove(it) } // first: they make room
        unsaved.keys.toList().forEach { store(it, unsaved.getValue(it)!!); unsaved.remove(it) } // in order: the sync cursor must not get ahead of the rows
        true
    } catch (e: Throwable) { warn("Could not save: " + e.message); if (report) failed(); false }

    private fun keys(prefix: String) = (0 until size()).mapNotNull(::keyAt).filter { it.startsWith(prefix) }

    /** The first start over the Expo web app. Its data stays where it is, as a safety copy. */
    private fun bringOldDataOver() {
        if (keys(ROW).isNotEmpty() || keys(KV).isNotEmpty()) return
        // shortcut: old data that cannot be read is left in the browser and skipped, so the app still opens and saves.
        val (rows, kv) = runCatching { oldWebData(::read) }.onFailure { warn("Could not read the old save: " + it.message) }.getOrNull() ?: return
        write(rows, emptyList(), kv)
        if (unsaved.isEmpty()) return
        unsaved.clear(); (keys(ROW) + keys(KV)).forEach(::drop) // half a board would never be completed
        error("No room to bring over the old data")
    }

    override fun load(): Pair<List<Row>, Map<String, String>> {
        bringOldDataOver()
        val rows = keys(ROW).mapNotNull { key -> runCatching { rowOf(key.removePrefix(ROW), AppJson.parseToJsonElement(read(key)!!).jsonObject) }.getOrNull() }
        return rows to keys(KV).associate { it.removePrefix(KV) to read(it)!! }
    }

    override fun write(rows: List<Row>, removed: List<String>, kv: Map<String, String?>) {
        rows.forEach { r ->
            val j: JsonObject = buildJsonObject { put("json", r.json); put("ver", r.ver); put("base", r.base); put("dirty", r.dirty) }
            queue(ROW + r.k, j.toString())
        }
        removed.forEach { queue(ROW + it, null) }
        kv.forEach { (k, v) -> queue(KV + k, v) }
        flush()
    }

    override fun keep(key: String, value: String): Boolean {
        queue(KV + key, value)
        return flush(report = false).also { if (!it) unsaved.remove(KV + key) }
    }

    override fun wipe() { unsaved.clear(); (keys(ROW) + keys(KV) + OldWebKeys).forEach(::drop) }
}

class WebPlatform : Platform {
    init { followAccount("db:secret:session") }
    override val storage: Storage = LocalStorage()
    override val calm get() = lessMotion()
    override val debug = host() == "localhost"
    override fun secret(key: String) = read("db:secret:$key")
    override fun setSecret(key: String, value: String?) { if (value == null) drop("db:secret:$key") else store("db:secret:$key", value) }
    override val google: (suspend () -> String?)? = null // Google sign-in is offered in the Android app only
    override fun watchForeground(on: (Boolean) -> Unit) = visibility(on)

    override suspend fun http(method: String, url: String, headers: Map<String, String>, body: String?): HttpResponse = suspendCoroutine { done ->
        val json = JsonObject(headers.mapValues { JsonPrimitive(it.value) }).toString()
        send(method, url, json, body) { status, text -> done.resume(HttpResponse(status, text)) }
    }
}
