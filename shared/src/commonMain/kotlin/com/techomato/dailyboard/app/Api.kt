// Calls to the DailyBoard server (techomato-dailyboard-api). Every call carries the Firebase sign-in token.
package com.techomato.dailyboard.app

import com.techomato.dailyboard.data.AppJson
import com.techomato.dailyboard.sync.Applied
import com.techomato.dailyboard.sync.Change
import com.techomato.dailyboard.sync.Page
import com.techomato.dailyboard.sync.PushResult
import com.techomato.dailyboard.sync.Remote
import com.techomato.dailyboard.sync.Server
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

class ApiError(val status: Int, val code: String) : Exception(code)

private fun JsonObject.text(k: String) = (this[k] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content
private fun JsonObject.num(k: String) = getValue(k).jsonPrimitive.content.toLong()
private fun JsonObject.flag(k: String) = text(k) == "true"
private fun JsonObject.list(k: String): List<JsonObject> = (this[k] as? JsonArray).orEmpty().map { it.jsonObject }
private fun remote(j: JsonObject) = Remote(j.text("col")!!, j.text("id")!!, j.num("ver"), j["data"]?.takeIf { it !is JsonNull }, j.flag("del"))

class Api(private val platform: Platform, url: String) {
    private val base = url.trimEnd('/')
    val on = base.isNotEmpty()

    /** token(refresh) returns null when signed out, or when the account is no longer the one the caller started with. */
    private suspend fun call(token: suspend (Boolean) -> String?, method: String, path: String, body: JsonElement? = null): JsonObject {
        suspend fun once(refresh: Boolean): HttpResponse {
            val t = token(refresh) ?: throw ApiError(401, "signed_out")
            val headers = mutableMapOf("Authorization" to "Bearer $t")
            if (body != null) headers["Content-Type"] = "application/json"
            return platform.http(method, base + path, headers, body?.toString())
        }
        var r = once(false)
        if (r.status == 401) r = once(true) // the token may have just expired
        if (r.status == 0) throw ApiError(0, "network")
        val data = runCatching { AppJson.parseToJsonElement(r.body).jsonObject }.getOrNull()
        if (r.status !in 200..299) throw ApiError(r.status, data?.text("error") ?: "http_${r.status}")
        return data ?: if (r.body.isBlank()) JsonObject(emptyMap()) else throw ApiError(r.status, "bad_reply")
    }

    /** The sync calls for one account. Stops as soon as [current] is no longer [uid], so one account's items never reach another. */
    fun sync(uid: String, current: () -> String?, token: suspend (Boolean) -> String?): Server = object : Server {
        private fun same() { if (current() != uid) throw ApiError(401, "signed_out") }
        private val mine: suspend (Boolean) -> String? = { refresh -> if (current() == uid) token(refresh) else null }

        override suspend fun pull(since: Long, limit: Int, full: Boolean): Page {
            val j = call(mine, "GET", "/v1/sync?since=$since&limit=$limit" + if (full) "&full=1" else "")
            same()
            return Page(j.list("changes").map(::remote), j.num("cursor"), j.flag("more"), j.flag("reset"))
        }

        override suspend fun push(device: String, changes: List<Change>): PushResult {
            val body = buildJsonObject {
                put("device", device)
                put("changes", buildJsonArray {
                    changes.forEach { c ->
                        add(buildJsonObject {
                            put("col", c.col); put("id", c.id)
                            c.data?.let { put("data", it) }
                            if (c.del) put("del", true)
                            put("base", c.base)
                        })
                    }
                })
            }
            val j = call(mine, "POST", "/v1/sync", body)
            same()
            return PushResult(j.list("applied").map { Applied(it.text("col")!!, it.text("id")!!, it.num("ver")) }, j.list("conflicts").map(::remote))
        }
    }

    /** Deletes everything the server holds for this account. */
    suspend fun deleteAccount(token: suspend (Boolean) -> String?) { call(token, "DELETE", "/v1/account") }
}
