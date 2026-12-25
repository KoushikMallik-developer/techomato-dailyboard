package com.techomato.dailyboard.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

val AppJson = Json { ignoreUnknownKeys = true; encodeDefaults = true; explicitNulls = false; coerceInputValues = true; isLenient = true }

fun State.encode(): String = AppJson.encodeToString(State.serializer(), this)
fun State.deepCopy(): State = AppJson.decodeFromString(State.serializer(), encode())

private fun decode(x: JsonObject) = AppJson.decodeFromJsonElement(State.serializer(), x)
/** Whether this version can read [value] as the board's [field]. */
fun decodes(field: String, value: JsonElement): Boolean = runCatching { decode(JsonObject(mapOf(field to value))) }.isSuccess

/** Turns saved text into a State. Throws when the text is not a JSON object, so the caller can keep a copy instead of overwriting it.
 * A list item of the wrong shape is left out; any other field of the wrong shape falls back to its empty default. */
fun load(raw: String?): State =
    if (raw.isNullOrEmpty()) State() else loadObject(AppJson.parseToJsonElement(raw).jsonObject)

fun loadObject(o: JsonObject): State {
    val s = runCatching { decode(o) }.getOrElse {
        decode(JsonObject(buildMap {
            o.forEach { (k, v) ->
                if (decodes(k, v)) put(k, v)
                else if (v is JsonArray) put(k, JsonArray(v.filter { decodes(k, JsonArray(listOf(it))) }))
            }
        }))
    }
    s.tidy()
    return s
}

/** What has to happen to any board that comes in: unknown widgets dropped, new ones added, repeats rolled forward. */
fun State.tidy() {
    order.retainAll { it in AllWidgets }
    AllWidgets.forEach { if (it !in order) { order.add(it); on[it] = true } }
    alerts.lead = 15
    purgeTrash()
    rollEvents()
    rollSubs()
    rollAlarms()
}
