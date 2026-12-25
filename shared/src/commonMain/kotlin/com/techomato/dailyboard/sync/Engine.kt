// Sync engine: the device keeps every record in local storage as the main copy, sends its changes to the DailyBoard server item
// by item, and takes in other devices' changes. Storage and server are passed in, so the tests run two devices against a fake server.
// Call it from one thread only.
package com.techomato.dailyboard.sync

import com.techomato.dailyboard.data.AppJson
import com.techomato.dailyboard.data.State
import com.techomato.dailyboard.data.decodes
import com.techomato.dailyboard.data.encode
import com.techomato.dailyboard.data.load
import kotlin.random.Random
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** One record on this device. json null: deleted here, not yet confirmed. ver: the server version base is from (0: never on the server). */
data class Row(val k: String, val json: String?, val ver: Long, val base: String?, val dirty: Boolean)

interface Storage {
    fun load(): Pair<List<Row>, Map<String, String>>
    /** Saves rows, removes keys and sets (or, with null, deletes) settings, all at once. May finish later, but in order. */
    fun write(rows: List<Row>, removed: List<String>, kv: Map<String, String?>)
    fun wipe()
    /** True where several open copies of the app use this storage at once (browser tabs). */
    val sharedByTabs: Boolean get() = false
    /** The setting as stored right now, which another tab may have changed. Only asked where [sharedByTabs]. */
    fun stored(key: String): String? = null
    /** Another tab changed accounts: start this one again from what is stored. */
    fun reload() {}
    /** Saves a setting and says whether it really is on disk. */
    fun keep(key: String, value: String): Boolean { write(emptyList(), emptyList(), mapOf(key to value)); return true }
    /** [fail] is called, on any thread, when a write did not reach the disk. */
    fun watchFailures(fail: () -> Unit) {}
}

data class Change(val col: String, val id: String, val data: JsonElement?, val del: Boolean, val base: Long)
data class Remote(val col: String, val id: String, val ver: Long, val data: JsonElement? = null, val del: Boolean = false)
data class Page(val changes: List<Remote>, val cursor: Long, val more: Boolean, val reset: Boolean = false)
data class Applied(val col: String, val id: String, val ver: Long)
data class PushResult(val applied: List<Applied>, val conflicts: List<Remote>)

interface Server {
    /** full: this is a later page of a download that started from nothing, so the server must not ask for another rebuild. */
    suspend fun pull(since: Long, limit: Int, full: Boolean): Page
    suspend fun push(device: String, changes: List<Change>): PushResult
}

/** The old board could not be copied aside, so nothing was changed. */
class NotKept : Exception()

/** Ids this device hands out start at its own random block of a billion, so two devices never give two new items the same id. */
fun idBlock(r: Double = Random.nextDouble()): Long = (1 + (r * 8e6).toLong()) * 1_000_000_000L

private class Live(val k: String, var json: String?, var ver: Long, var base: String?, var dirty: Boolean, var rev: Int = 0) // rev: bumped on every local change, so a reply for an older send cannot mark a newer edit as saved
private fun Live.row() = Row(k, json, ver, base, dirty)

private fun localOf(s: State): JsonObject = JsonObject(toJson(s).filterKeys { it in LocalOnly })

class Engine private constructor(private val store: Storage) {
    private val rows = LinkedHashMap<String, Live>()
    private var seen: Map<String, String> = emptyMap() // the records of the board as last saved or loaded: save() only writes what differs from it
    private val kv = HashMap<String, String>()
    private var busy = false
    private var owner: String? = null // the account the stored board belongs to, as this engine last read or wrote it

    /** True when another tab has given the storage to a different account: nothing from this one may be written any more. */
    private fun stale(): Boolean = (store.sharedByTabs && store.stored("owner") != owner).also { if (it) store.reload() }

    companion object {
        /** The stored board, without writing anything: for planning reminders while the app is closed. Throws when it cannot be read. */
        fun peek(store: Storage): State {
            val (rows, kv) = store.load()
            val local = runCatching { parse(kv["local"]!!) as JsonObject }.getOrElse { JsonObject(emptyMap()) }
            return fromRecords(LinkedHashMap<String, String>().also { m -> rows.forEach { r -> r.json?.let { m[r.k] = it } } }, local) ?: State() // nothing stored yet
        }

        /** Opens local storage and builds the board. */
        fun open(store: Storage): Pair<Engine, State> {
            val e = Engine(store)
            val (rows, kv) = store.load()
            e.kv.putAll(kv)
            e.owner = kv["owner"]
            rows.forEach { e.rows[it.k] = Live(it.k, it.json, it.ver, it.base, it.dirty) }
            val local = runCatching { parse(kv["local"]!!) as JsonObject }.getOrElse { JsonObject(emptyMap()) }
            val state = e.build(local) // throws rather than start from an empty board, which save() would read as "everything was deleted"
            if (e.kv["idbase"] == null) e.setKv(mapOf("idbase" to idBlock().toString()))
            if (store.sharedByTabs) {
                // Tabs share what is stored, so each takes its own ids or two new items would overwrite each other.
                e.kv["idbase"] = idBlock().toString()
                state.nid = e.idbase()
            } else state.nid = maxOf(state.nid, e.idbase())
            e.save(state)
            return e to state
        }
    }

    private fun idbase() = kv["idbase"]?.toLongOrNull() ?: 0
    private fun liveMap() = LinkedHashMap<String, String>().also { m -> rows.values.forEach { r -> r.json?.let { m[r.k] = it } } }

    fun get(k: String): String? = kv[k]
    fun setKv(set: Map<String, String?>) {
        set.forEach { (k, v) -> if (v == null) kv.remove(k) else kv[k] = v }
        persist(emptyList(), emptyList(), set)
    }
    /** Changes not yet on the server. */
    fun pending(): Int = rows.values.count { it.dirty }

    private fun persist(changed: List<Live>, removed: List<String>, set: Map<String, String?>) {
        if (changed.isEmpty() && removed.isEmpty() && set.isEmpty()) return
        if (stale()) return
        store.write(changed.map { it.row() }, removed.toList(), set.toMap())
        if ("owner" in set) owner = set["owner"]
    }

    /** A safety copy. False when it is not on disk, and then nothing may be removed. */
    fun keep(key: String, value: String): Boolean {
        if (stale() || !store.keep(key, value)) return false
        kv[key] = value
        return true
    }

    /** The board the records describe. Sets [seen] so that save() never deletes or overwrites a record this version cannot read. */
    private fun build(local: JsonObject): State {
        val live = liveMap()
        val state = fromRecords(live, local) ?: State()
        val built = toRecords(state)
        seen = LinkedHashMap<String, String>().also { out ->
            live.forEach { (k, json) ->
                val (col, id) = splitKey(k)
                val value = runCatching { parse(json) }.getOrNull()
                val readable = json == built[k] || value != null && when (col) { // unchanged by loading: no need to check
                    in Lists -> decodes(col, JsonArray(listOf(value)))
                    "meta" -> decodes(id, value)
                    else -> true
                }
                if (k in built) out[k] = if (readable) json else built.getValue(k)
                else if (readable && col in Lists) out[k] = json // the loader removed it on purpose (old trash)
            }
        }
        return state
    }

    /** Records what changed on the board since the last save. Only the items that differ are written and marked for sending. */
    fun save(state: State) {
        val next = toRecords(state)
        val changed = mutableListOf<Live>()
        val removed = mutableListOf<String>()
        next.forEach { (k, json) ->
            if (seen[k] == json) return@forEach
            val r = rows[k] ?: Live(k, null, 0, null, false)
            if (r.json == json) return@forEach
            val was = seen[k]
            // Another device's change came in after the board was last built: merge this edit onto it instead of overwriting it.
            val theirs = r.json
            r.json = if (was != null && theirs != null && theirs != was) stable(merge3(parse(was), parse(json), parse(theirs))) else json
            r.dirty = true; r.rev++
            rows[k] = r; changed.add(r)
        }
        seen.keys.forEach { k ->
            if (k in next) return@forEach
            val r = rows[k]
            if (r?.json == null) return@forEach
            if (r.ver == 0L) { rows.remove(k); removed.add(k) } // never reached the server: nothing to delete there
            else { r.json = null; r.dirty = true; r.rev++; changed.add(r) }
        }
        seen = next
        val local = stable(localOf(state))
        val set = if (local != kv["local"]) mapOf("local" to local) else emptyMap()
        kv.putAll(set)
        persist(changed, removed, set)
    }

    /** Takes the board from the records after other devices' changes came in, keeping edits made meanwhile ([current]). */
    fun absorb(current: State): State {
        save(current) // edits made while syncing count as local changes
        val next = build(localOf(current))
        next.nid = maxOf(next.nid, current.nid)
        save(next) // tidy-ups the loader made (repeats rolled forward) are saved like edits
        return next
    }

    /** Ties local data to the signed-in account. Another account's data is kept aside (kv "before:<account>") and the board starts empty:
     * returns that empty board. Data made before any sign-in joins the account as new items.
     * [restore]: there is no server to download from, so give the account back the board kept aside for it. */
    fun attach(uid: String, current: State, restore: Boolean = false): State? {
        if (kv["owner"] == uid) return null
        var fresh: State? = null
        val kept = if (restore) kv["before:$uid"]?.let { load(it) } else null
        if (kv["owner"] != null || kept != null) { // no owner but a kept board: the last account here was deleted
            kv["owner"]?.let { if (!keep("before:$it", current.encode())) throw NotKept() }
            val gone = rows.keys.toList()
            rows.clear(); seen = emptyMap()
            persist(emptyList(), gone, emptyMap())
            fresh = (kept ?: State()).also { it.nid = maxOf(it.nid, idbase()) }
        }
        unsend()
        setKv(mapOf("owner" to uid, "cursor" to "0", "fresh" to "1"))
        if (fresh != null) save(fresh)
        return fresh
    }

    /** Marks everything here as never sent: for a new account, or when the server's copy was erased but the login stayed. */
    fun unsend() {
        val gone = rows.values.filter { it.json == null }.map { it.k }
        gone.forEach { rows.remove(it) }
        rows.values.forEach { it.ver = 0; it.base = null; it.dirty = true; it.rev++ }
        persist(rows.values.toList(), gone, mapOf("cursor" to "0"))
        kv["cursor"] = "0"
    }

    /** Forgets this account's data on this device (account deleted). Other accounts' kept-aside boards stay. */
    fun wipe() {
        if (stale()) return
        rows.clear(); seen = emptyMap()
        val own = "before:${kv["owner"]}"
        val keep = kv.filterKeys { it == "idbase" || (it.startsWith("before:") && it != own) }
        kv.clear(); kv.putAll(keep)
        store.wipe()
        store.write(emptyList(), emptyList(), keep)
        owner = null
    }

    /** Sends local changes and takes in other devices' changes. Returns true when the board changed (call absorb). */
    suspend fun sync(server: Server, device: String): Boolean {
        if (busy) return false
        busy = true
        try {
            var changed = pull(server)
            for (round in 0 until 5) {
                val dirty = rows.values.filter { it.dirty }
                if (dirty.isEmpty()) break
                var clashes = 0
                // Items the server already holds go in groups of their own, first: a full account refuses a whole group that holds new items, and edits must not wait behind them.
                val (old, new) = dirty.partition { it.ver > 0 }
                for (chunk in old.chunked(500) + new.chunked(500)) {
                    val sent = chunk.associate { it.k to Triple(it.rev, it.json, it.ver) }
                    val res = server.push(device, sent.map { (k, s) ->
                        val (col, id) = splitKey(k)
                        Change(col, id, s.second?.let(::parse), s.second == null, s.third)
                    })
                    val touched = mutableListOf<Live>()
                    val removed = mutableListOf<String>()
                    for (a in res.applied) {
                        val k = recKey(a.col, a.id)
                        val s = sent[k] ?: continue
                        val r = rows[k]
                        if (r == null) { // deleted here while it was being sent: delete it on the server too
                            if (s.second != null) { val t = Live(k, null, a.ver, null, true, 1); rows[k] = t; touched.add(t) }
                            continue
                        }
                        if (r.rev == s.first) {
                            if (r.json == null) { rows.remove(k); removed.add(k); continue }
                            r.ver = a.ver; r.base = r.json; r.dirty = false
                        } else { r.ver = a.ver; r.base = s.second } // edited again meanwhile: still to send, on top of what the server has
                        touched.add(r)
                    }
                    for (c in res.conflicts) { clashes++; if (apply(c, touched, removed)) changed = true }
                    persist(touched, removed, emptyMap())
                }
                if (clashes == 0) break
            }
            return changed
        } finally { busy = false }
    }

    private suspend fun pull(server: Server): Boolean {
        var since = kv["cursor"]?.toLongOrNull() ?: 0
        var changed = false
        var all: MutableSet<String>? = null
        var full = since == 0L
        for (page in 0 until 1000) {
            val p = server.pull(since, 500, full && since > 0)
            if (p.reset && all == null) { all = mutableSetOf(); full = true }
            val touched = mutableListOf<Live>()
            val removed = mutableListOf<String>()
            for (c in p.changes) { all?.add(recKey(c.col, c.id)); if (apply(c, touched, removed)) changed = true }
            since = p.cursor
            // A rebuild keeps the old position until its last page: stopped halfway, the next sync rebuilds again instead of skipping the sweep.
            val save = if (all == null || !p.more) mapOf("cursor" to since.toString()) else emptyMap()
            kv.putAll(save)
            persist(touched, removed, save)
            if (!p.more) {
                if (all != null) sweep(all).also { if (it) changed = true } // only after a complete list
                break
            }
        }
        if (kv["fresh"] != null) setKv(mapOf("fresh" to null))
        return changed
    }

    /** The server had cleaned up deletes this device never saw: whatever it no longer has is gone. */
    private fun sweep(all: Set<String>): Boolean {
        var changed = false
        val touched = mutableListOf<Live>()
        val removed = mutableListOf<String>()
        rows.values.toList().forEach { r ->
            if (r.k in all) return@forEach
            if (!r.dirty) { rows.remove(r.k); removed.add(r.k); changed = true }
            else if (r.json == null) { rows.remove(r.k); removed.add(r.k) }
            else { r.ver = 0; r.base = null; touched.add(r) } // edited here: send it as new
        }
        persist(touched, removed, emptyMap())
        return changed
    }

    /** Takes in one server record. Returns true when the board's content changed. */
    private fun apply(c: Remote, touched: MutableList<Live>, removed: MutableList<String>): Boolean {
        val k = recKey(c.col, c.id)
        val r = rows[k]
        val theirs = if (c.del) null else c.data?.let(::stable)
        if (r == null) {
            if (theirs == null) return false
            val n = Live(k, theirs, c.ver, theirs, false)
            rows[k] = n; touched.add(n)
            return true
        }
        if (c.ver <= r.ver) return false // already have this or newer
        val mine = r.json
        if (!r.dirty) {
            if (theirs == null) { rows.remove(k); removed.add(k); return true }
            r.json = theirs; r.base = theirs; r.ver = c.ver; touched.add(r)
            return mine != theirs
        }
        // Changed here and elsewhere.
        if (theirs == null) {
            if (mine == null) { rows.remove(k); removed.add(k); return false } // deleted on both
            r.ver = c.ver; r.base = null; touched.add(r) // deleted elsewhere, edited here: the edit wins and brings it back
            return false
        }
        if (mine == null) { r.json = theirs; r.base = theirs; r.ver = c.ver; r.dirty = false; r.rev++; touched.add(r); return true } // deleted here, edited elsewhere: keep their edit
        val col = splitKey(k).first
        val base = r.base?.let(::parse)
        val merged = if (base == null && kv["fresh"] != null && (col == "meta" || col == "order")) theirs // a new device's default settings never replace the account's
        else stable(merge3(base, parse(mine), parse(theirs)))
        r.json = merged; r.base = theirs; r.ver = c.ver; r.dirty = merged != theirs; r.rev++
        touched.add(r)
        return merged != mine
    }
}
