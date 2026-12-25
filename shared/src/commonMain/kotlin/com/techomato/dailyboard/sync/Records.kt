// The board as separate synced items ("records"), and the field-by-field merge used when two devices changed the same item.
package com.techomato.dailyboard.sync

import com.techomato.dailyboard.data.AppJson
import com.techomato.dailyboard.data.State
import com.techomato.dailyboard.data.load
import com.techomato.dailyboard.data.loadObject
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Lists whose items sync one by one. Each item is the record "<list>/<id>". */
val Lists = listOf("habits", "personal", "office", "spend", "goals", "journal", "events", "watch", "notes", "learn", "proj", "alarms", "dates", "bills", "shop", "subs", "docs", "trips", "meds", "weight")
/** Kept on this device only: what has already rung here, snoozes, and the next id this device hands out. */
val LocalOnly = listOf("fired", "snz", "nid")

private fun sorted(v: JsonElement): JsonElement = when (v) {
    is JsonObject -> JsonObject(v.keys.sorted().associateWith { sorted(v.getValue(it)) })
    is JsonArray -> JsonArray(v.map(::sorted))
    is JsonPrimitive -> number(v)
}
/** One spelling for a number: the server hands 1.0E7 back as 10000000.0, which would otherwise be re-sent as a change for ever. */
private fun number(v: JsonPrimitive): JsonPrimitive {
    if (v.isString || v.content.none { it in ".eE" }) return v
    val d = v.content.toDoubleOrNull() ?: return v
    return if (d % 1.0 == 0.0 && d > -9e15 && d < 9e15) JsonPrimitive(d.toLong()) else JsonPrimitive(d)
}
/** JSON with object keys sorted, so comparing text compares content. */
fun stable(v: JsonElement): String = sorted(v).toString()
fun parse(json: String): JsonElement = AppJson.parseToJsonElement(json)

fun recKey(col: String, id: String) = "$col/$id"
fun splitKey(k: String): Pair<String, String> = k.substringBefore('/') to k.substringAfter('/')

fun toJson(s: State): JsonObject = AppJson.encodeToJsonElement(State.serializer(), s).jsonObject

/** One record per list item, one per setting ("meta/<field>") and one per list holding its order ("order/<list>"). */
fun toRecords(s: State): LinkedHashMap<String, String> {
    val out = LinkedHashMap<String, String>()
    toJson(s).forEach { (k, v) ->
        if (k in LocalOnly) return@forEach
        if (k in Lists) {
            val items = v as JsonArray
            items.forEach { out[recKey(k, it.jsonObject.getValue("id").jsonPrimitive.content)] = stable(it) }
            out[recKey("order", k)] = JsonArray(items.map { it.jsonObject.getValue("id") }).toString()
        } else out[recKey("meta", k)] = stable(v)
    }
    return out
}

/** Builds the board from records. Returns null when there are no settings at all. [local] holds the device-only fields. */
fun fromRecords(recs: Map<String, String>, local: JsonObject = JsonObject(emptyMap())): State? {
    val meta = LinkedHashMap<String, JsonElement>()
    val items = HashMap<String, LinkedHashMap<String, JsonElement>>()
    val orders = HashMap<String, List<String>>()
    recs.forEach { (key, json) ->
        val (col, id) = splitKey(key)
        val v = runCatching { parse(json) }.getOrNull() ?: return@forEach // one broken record must not lose the rest
        when (col) {
            "meta" -> meta[id] = v
            "order" -> if (v is JsonArray) orders[id] = v.mapNotNull { (it as? JsonPrimitive)?.content }
            in Lists -> if (v is JsonObject) items.getOrPut(col) { LinkedHashMap() }[id] = v
        }
    }
    if (meta.isEmpty()) return null
    Lists.forEach { k ->
        val m = items[k] ?: LinkedHashMap()
        val out = mutableListOf<JsonElement>()
        orders[k].orEmpty().forEach { id -> m.remove(id)?.let(out::add) }
        m.entries.sortedBy { it.key.toLongOrNull() ?: 0 }.forEach { out.add(it.value) } // items whose place was lost to a clash go last
        meta[k] = JsonArray(out)
    }
    meta.putAll(local)
    return loadObject(JsonObject(meta))
}

/** The Expo app's older single-blob save, as rows still to be sent. Throws when the text is not a board. */
fun blobRows(raw: String): List<Row> = toRecords(load(raw)).map { Row(it.key, it.value, 0, null, true) }

/** One stored row, as browser storage holds it: {"json","ver","base","dirty"}. */
fun rowOf(k: String, j: JsonObject): Row {
    fun text(name: String) = (j[name] as? JsonPrimitive)?.takeIf { it.isString }?.content
    return Row(k, text("json"), j.getValue("ver").jsonPrimitive.content.toLong(), text("base"), j.getValue("dirty").jsonPrimitive.content.let { it == "true" || it == "1" }) // the Expo app wrote 1 or 0
}

/** Where the Expo web app kept the board: item by item, and before that as one piece of text. */
val OldWebKeys = listOf("dailyboard:rec", "dailyboard:kv", "techomato-lifeboard:v2", "techomato-lifeboard:v2:uid")

/** What the Expo web app left in this browser, or null when it left nothing. Throws when it cannot be read. */
fun oldWebData(read: (String) -> String?): Pair<List<Row>, Map<String, String>>? {
    val (rec, kv, blob, uid) = OldWebKeys.map(read)
    val rows = rec?.let { parse(it).jsonObject.map { (k, j) -> rowOf(k, j.jsonObject) } }.orEmpty()
    val settings = kv?.let { parse(it).jsonObject.mapValues { (_, v) -> v.jsonPrimitive.content } }.orEmpty()
    if (rows.isNotEmpty() || "migrated" in settings) return rows to settings
    return blob?.let { blobRows(it) to (uid?.let { u -> mapOf("owner" to u) } ?: emptyMap()) }
}

/* ---------- merging ---------- */
private fun same(a: JsonElement?, b: JsonElement?) = if (a == null || b == null) a == b else a == b || stable(a) == stable(b)
private fun isPrim(v: JsonElement) = v is JsonPrimitive && v !is JsonNull
private fun idOf(v: JsonElement): String? = ((v as? JsonObject)?.get("id") as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content
private fun <T> uniq(a: List<T>) = a.toSet().size == a.size

/** Both sides' additions and removals are kept, in local order. */
fun <T> mergeOrder(base: List<T>, local: List<T>, remote: List<T>, key: (T) -> String): List<T> {
    val kb = base.map(key).toSet()
    val kl = local.map(key).toSet()
    val kr = remote.map(key).toSet()
    val out = local.filter { !(key(it) in kb && key(it) !in kr) }.toMutableList() // the other side removed it
    remote.forEachIndexed { i, x ->
        if (key(x) in kb || key(x) in kl) return@forEachIndexed // only items the other side added
        var at = 0 // after the nearest earlier remote item that is already placed
        for (j in i - 1 downTo 0) {
            val p = out.indexOfFirst { key(it) == key(remote[j]) }
            if (p >= 0) { at = p + 1; break }
        }
        out.add(at, x)
    }
    return out
}

/** Three-way merge. base: the last version both sides agreed on (null when unknown). Changes made on one side are kept; where both
 * changed the same field, the local change wins. Objects merge key by key, lists of ids or names merge as sets, lists of items
 * with an id merge item by item; any other list (logs, checklists) merges by content, so an entry edited on both sides is kept twice. */
fun merge3(base: JsonElement?, local: JsonElement, remote: JsonElement): JsonElement {
    if (same(local, remote)) return local
    if (base != null && same(base, local)) return remote
    if (base != null && same(base, remote)) return local
    if (local is JsonObject && remote is JsonObject) {
        val b = base as? JsonObject
        val out = LinkedHashMap<String, JsonElement>()
        for (k in local.keys + remote.keys) {
            val bk = b?.get(k)
            val l = local[k]
            val r = remote[k]
            val v = when {
                l != null && r != null -> merge3(bk, l, r)
                l != null -> if (bk != null && same(bk, l)) null else l
                else -> if (bk != null && same(bk, r)) null else r
            }
            if (v != null) out[k] = v
        }
        if (b != null) addTotals(out, b, local, remote)
        higherWater(out, b, local, remote)
        return JsonObject(out)
    }
    if (local is JsonArray && remote is JsonArray) {
        val b = base as? JsonArray ?: JsonArray(emptyList())
        val all = listOf<List<JsonElement>>(b, local, remote)
        if (all.all { a -> a.all(::isPrim) && uniq(a) }) return JsonArray(mergeOrder(b, local, remote) { it.toString() })
        if (all.all { a -> a.all { idOf(it) != null } && uniq(a.map(::idOf)) }) {
            val mb = b.associateBy { idOf(it)!! }
            val ml = local.associateBy { idOf(it)!! }
            val mr = remote.associateBy { idOf(it)!! }
            return JsonArray(mergeOrder(b, local, remote) { idOf(it)!! }.map { x ->
                val id = idOf(x)!!
                if (id in ml && id in mr) merge3(mb[id], ml.getValue(id), mr.getValue(id)) else x
            })
        }
        val (nb, nl, nr) = all.map(::byContent)
        return JsonArray(mergeOrder(nb.keys.toList(), nl.keys.toList(), nr.keys.toList()) { it }.map { nl[it] ?: nr.getValue(it) })
    }
    return local
}

/** Keyed by what an entry holds, numbered so that two equal entries stay two. */
private fun byContent(a: List<JsonElement>): Map<String, JsonElement> {
    val seen = HashMap<String, Int>()
    return a.associateBy { val s = stable(it); val n = seen.getOrElse(s) { 0 }; seen[s] = n + 1; "$n:$s" }
}

private fun amount(v: JsonElement?): Double? = (v as? JsonPrimitive)?.content?.toDoubleOrNull()

/** A goal's "cur" and a course's "done" grow with each log entry. When both sides moved them, the other side's new entries are added on. */
private fun addTotals(out: MutableMap<String, JsonElement>, base: JsonObject, local: JsonObject, remote: JsonObject) {
    val logs = listOf(base, local, remote).map { byContent(it["log"] as? JsonArray ?: return) }
    val new = logs[2].filterKeys { it !in logs[0] && it !in logs[1] }.values.mapNotNull { it as? JsonObject }
    val added = new.sumOf { amount(it["v"]) ?: 0.0 }
    if (added == 0.0) return
    for (k in listOf("cur", "done")) {
        val (b, l, r) = listOf(base, local, remote).map { amount(it[k]) ?: continue }
        if (l != b && r != b) out[k] = number(JsonPrimitive(l + added))
    }
    // a course whose two halves together reach the total is finished
    val total = amount(out["total"]) ?: return
    if (total > 0 && (amount(out["done"]) ?: 0.0) >= total && (out["st"] as? JsonPrimitive)?.content != "done") {
        out["st"] = JsonPrimitive("done")
        new.mapNotNull { (it["d"] as? JsonPrimitive)?.content }.maxOrNull()?.let { out["f"] = JsonPrimitive(it) }
    }
}

/** Glasses are one number a day. When both sides changed it, the higher one stands: adding them would count a resent change twice. */
private fun higherWater(out: MutableMap<String, JsonElement>, base: JsonObject?, local: JsonObject, remote: JsonObject) {
    val l = local["water"] as? JsonObject ?: return
    val r = remote["water"] as? JsonObject ?: return
    val b = base?.get("water") as? JsonObject
    val merged = out["water"] as? JsonObject ?: return
    out["water"] = JsonObject(merged.mapValues { (day, v) ->
        val was = amount(b?.get(day))
        val x = amount(l[day])
        val y = amount(r[day])
        if (x != null && y != null && x != was && y != was && y > x) r.getValue(day) else v
    })
}
