// Firebase sign-in over its REST API, so Android and the web share one implementation.
package com.techomato.dailyboard.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.techomato.dailyboard.data.AppJson
import com.techomato.dailyboard.data.nowMillis
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** code: a Firebase error name ("EMAIL_EXISTS"), or "network", "server", "google". */
class AuthError(val code: String) : Exception(code)

@Serializable
data class Session(
    val uid: String,
    val email: String = "",
    val refresh: String,
    val token: String,
    val expires: Long,
    val signedIn: Long,
    val verified: Boolean = false,
)

/** The sign-in the Expo app left on the phone (the Firebase SDK's own record), as a session to store. Null when it is not usable. */
fun expoSession(json: String): String? = runCatching {
    val u = AppJson.parseToJsonElement(json).jsonObject
    val t = u.getValue("stsTokenManager").jsonObject
    Session(
        uid = u.str("uid"), email = u.str("email"), refresh = t.str("refreshToken"), token = t.str("accessToken"),
        expires = t.str("expirationTime").toLongOrNull() ?: 0, signedIn = u.str("lastLoginAt").toLongOrNull() ?: 0, verified = u.str("emailVerified") == "true",
    )
}.getOrNull()?.takeIf { it.uid.isNotEmpty() && it.refresh.isNotEmpty() }?.let { AppJson.encodeToString(Session.serializer(), it) }

private const val ID = "https://identitytoolkit.googleapis.com/v1/accounts:"
private const val REFRESH = "https://securetoken.googleapis.com/v1/token"
/** The refresh token is no longer any good: the person is signed out, as the Firebase SDK would do. */
private val DEAD = listOf("TOKEN_EXPIRED", "INVALID_REFRESH_TOKEN", "USER_DISABLED", "USER_NOT_FOUND", "INVALID_GRANT")

private fun JsonObject.str(k: String) = (this[k] as? JsonPrimitive)?.content.orEmpty()

class Auth(private val platform: Platform, private val key: String, private val now: () -> Long = ::nowMillis) {
    val on = key.isNotBlank()
    var session by mutableStateOf(load())
        private set
    var onChange: () -> Unit = {}

    private fun load(): Session? = platform.secret("session")?.let { runCatching { AppJson.decodeFromString(Session.serializer(), it) }.getOrNull() }

    private fun put(s: Session?) {
        session = s
        platform.setSecret("session", s?.let { AppJson.encodeToString(Session.serializer(), it) })
        onChange()
    }

    private suspend fun send(url: String, type: String, body: String): JsonObject {
        val r = platform.http("POST", "$url?key=$key", mapOf("Content-Type" to type), body)
        if (r.status == 0) throw AuthError("network")
        val json = runCatching { AppJson.parseToJsonElement(r.body).jsonObject }.getOrNull() ?: throw AuthError("server")
        if (r.status !in 200..299) {
            // "WEAK_PASSWORD : Password should be…" - the name is the first word
            val message = (json["error"] as? JsonObject)?.str("message").orEmpty()
            throw AuthError(message.substringBefore(' ').ifEmpty { "server" })
        }
        return json
    }

    private suspend fun call(path: String, body: JsonObject) = send(ID + path, "application/json", body.toString())

    private fun sessionFrom(j: JsonObject, verified: Boolean) = Session(
        uid = j.str("localId"), email = j.str("email"), refresh = j.str("refreshToken"), token = j.str("idToken"),
        expires = now() + (j.str("expiresIn").toLongOrNull() ?: 3600) * 1000, signedIn = now(), verified = verified,
    )

    private suspend fun lookup(token: String): JsonObject =
        call("lookup", buildJsonObject { put("idToken", token) })["users"]?.jsonArray?.firstOrNull()?.jsonObject ?: throw AuthError("USER_NOT_FOUND")

    private fun credentials(email: String, password: String) = buildJsonObject {
        put("email", email.trim()); put("password", password); put("returnSecureToken", true)
    }

    suspend fun signIn(email: String, password: String) {
        val j = call("signInWithPassword", credentials(email, password))
        val verified = lookup(j.str("idToken"))["emailVerified"]?.jsonPrimitive?.content == "true"
        put(sessionFrom(j, verified))
    }

    suspend fun signUp(email: String, password: String) {
        val j = call("signUp", credentials(email, password))
        put(sessionFrom(j, false))
        runCatching { sendVerification() } // the account exists either way; the verify screen has a Resend button
    }

    suspend fun signInGoogle() {
        val choose = platform.google ?: return
        val idToken = choose() ?: return // chooser closed
        val j = call("signInWithIdp", buildJsonObject {
            put("postBody", "id_token=$idToken&providerId=google.com"); put("requestUri", "http://localhost"); put("returnSecureToken", true)
        })
        if (j.str("needConfirmation") == "true" || j.str("idToken").isEmpty()) throw AuthError("google")
        put(sessionFrom(j, j.str("emailVerified") == "true"))
    }

    suspend fun sendVerification() {
        val t = token() ?: return
        call("sendOobCode", buildJsonObject { put("requestType", "VERIFY_EMAIL"); put("idToken", t) })
    }

    suspend fun sendReset(email: String) {
        call("sendOobCode", buildJsonObject { put("requestType", "PASSWORD_RESET"); put("email", email.trim()) })
    }

    /** Asks Firebase again whether the email is verified; the fresh token is what tells the server so. */
    suspend fun checkVerified(): Boolean {
        val t = token() ?: return false
        if (lookup(t)["emailVerified"]?.jsonPrimitive?.content != "true") return false
        token(refresh = true)
        session?.let { put(it.copy(verified = true)) }
        return true
    }

    /** The current sign-in token, or null when signed out. refresh: get a new one even if the old one has not expired. */
    suspend fun token(refresh: Boolean = false): String? {
        val s = session ?: return null
        if (!refresh && now() < s.expires - 60_000) return s.token
        val j = try {
            send(REFRESH, "application/x-www-form-urlencoded", "grant_type=refresh_token&refresh_token=${s.refresh}")
        } catch (e: AuthError) {
            if (e.code in DEAD && session?.refresh == s.refresh) { put(null); return null }
            throw e
        }
        val current = session
        if (current?.uid != s.uid) return null // signed out or switched while this was on its way
        val next = current.copy(token = j.str("id_token"), refresh = j.str("refresh_token"), expires = now() + (j.str("expires_in").toLongOrNull() ?: 3600) * 1000)
        put(next)
        return next.token
    }

    suspend fun signOut() {
        put(null)
        runCatching { platform.googleSignOut() } // so the next sign-in offers the account chooser
    }

    /** Firebase only allows deleting a login soon after a sign-in, so an old session is told to sign in again first. */
    val recentSignIn get() = session.let { it != null && now() - it.signedIn <= 5 * 60_000 }

    suspend fun deleteLogin(token: String) {
        call("delete", buildJsonObject { put("idToken", token) })
        signOut()
    }
}

/** Turns a failure into something a person can act on. */
fun authMessage(e: Throwable): String = when (val code = (e as? AuthError)?.code ?: (e as? ApiError)?.code.orEmpty()) {
    "INVALID_EMAIL" -> "That email address is not valid."
    "WEAK_PASSWORD" -> "Use a password of at least 6 characters."
    "EMAIL_EXISTS" -> "That email already has an account. Sign in instead."
    "INVALID_LOGIN_CREDENTIALS", "INVALID_PASSWORD", "EMAIL_NOT_FOUND" -> "Wrong email or password."
    "TOO_MANY_ATTEMPTS_TRY_LATER" -> "Too many tries. Wait a few minutes and try again."
    "CREDENTIAL_TOO_OLD_LOGIN_AGAIN" -> "For safety, sign out, sign in again, then delete the account right away."
    "google" -> "Google sign-in is not set up correctly for this build, or that email already uses a password. Try email sign-in."
    "network" -> "No connection. Try again when you are online."
    else -> if (e is ApiError || code == "server") "The DailyBoard server had a problem. Try again in a minute." else "Something went wrong. Try again."
}
