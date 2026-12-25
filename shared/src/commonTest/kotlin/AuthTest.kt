import com.techomato.dailyboard.app.*
import com.techomato.dailyboard.sync.Row
import com.techomato.dailyboard.sync.Storage
import kotlinx.coroutines.test.runTest
import kotlin.test.*

private class Net : Platform {
    val secrets = HashMap<String, String>()
    val asked = mutableListOf<String>()
    var reply: (String) -> HttpResponse = { HttpResponse(0, "") }
    override val storage = object : Storage {
        override fun load() = emptyList<Row>() to emptyMap<String, String>()
        override fun write(rows: List<Row>, removed: List<String>, kv: Map<String, String?>) {}
        override fun wipe() {}
    }
    override suspend fun http(method: String, url: String, headers: Map<String, String>, body: String?): HttpResponse {
        asked.add("$method $url ${headers["Authorization"].orEmpty()}")
        return reply(url)
    }
    override fun secret(key: String) = secrets[key]
    override fun setSecret(key: String, value: String?) { if (value == null) secrets.remove(key) else secrets[key] = value }
    override val google: (suspend () -> String?)? = null
    override fun watchForeground(on: (Boolean) -> Unit) {}
}

private fun ok(body: String) = HttpResponse(200, body)
private fun signedIn(url: String) = when {
    "signInWithPassword" in url -> ok("""{"localId":"u1","email":"a@b.c","idToken":"t1","refreshToken":"r1","expiresIn":"3600"}""")
    "lookup" in url -> ok("""{"users":[{"emailVerified":true}]}""")
    else -> HttpResponse(500, "")
}

class AuthTest {
    @Test fun sessionSurvivesRestartAndExpires() = runTest {
        val net = Net().apply { reply = ::signedIn }
        var time = 1_000_000L
        val auth = Auth(net, "key") { time }
        auth.signIn(" a@b.c ", "secret1")
        assertEquals(true, auth.session?.verified)
        val again = Auth(net, "key") { time }
        assertEquals("u1", again.session?.uid)
        assertEquals("t1", again.token())
        assertTrue(again.recentSignIn)
        time += 3_600_000
        assertFalse(again.recentSignIn)
        net.reply = { ok("""{"id_token":"t2","refresh_token":"r2","expires_in":"3600"}""") }
        assertEquals("t2", again.token())

        net.reply = { HttpResponse(0, "") }
        assertEquals("network", assertFailsWith<AuthError> { again.token(refresh = true) }.code)
        assertNotNull(again.session, "offline does not sign out")

        net.reply = { HttpResponse(400, """{"error":{"message":"TOKEN_EXPIRED"}}""") }
        assertNull(again.token(refresh = true))
        assertNull(again.session)
        assertTrue(net.secrets.isEmpty())
    }

    @Test fun readsTheExpoSignIn() {
        val net = Net()
        net.secrets["session"] = expoSession(
            """{"uid":"u1","email":"a@b.c","emailVerified":true,"lastLoginAt":"5","stsTokenManager":{"refreshToken":"r","accessToken":"t","expirationTime":9}}""",
        )!!
        assertEquals(Session("u1", "a@b.c", "r", "t", 9, 5, true), Auth(net, "key").session)
        assertNull(expoSession("""{"uid":"u1"}"""))
        assertNull(expoSession("not json"))
    }

    @Test fun errorsReadWell() = runTest {
        val net = Net().apply { reply = { HttpResponse(400, """{"error":{"message":"WEAK_PASSWORD : Password should be at least 6 characters"}}""") } }
        val e = assertFailsWith<AuthError> { Auth(net, "key").signUp("a@b.c", "1") }
        assertEquals("Use a password of at least 6 characters.", authMessage(e))
    }

    @Test fun apiRetriesOnceAndKeepsAccountsApart() = runTest {
        val net = Net()
        val api = Api(net, "https://api.test/")
        var who = "u1"
        net.reply = { if (net.asked.size == 1) HttpResponse(401, "") else ok("""{"changes":[],"cursor":4,"more":false}""") }
        val server = api.sync("u1", { who }, { refresh -> if (refresh) "new" else "old" })
        assertEquals(4, server.pull(0, 500, false).cursor)
        assertEquals(listOf("GET https://api.test/v1/sync?since=0&limit=500 Bearer old", "GET https://api.test/v1/sync?since=0&limit=500 Bearer new"), net.asked)

        who = "u2" // someone else signed in: nothing more may be sent with their token for this account's items
        net.asked.clear()
        assertFailsWith<ApiError> { server.push("device-1234", emptyList()) }
        assertTrue(net.asked.isEmpty())

        net.reply = { HttpResponse(0, "") }
        assertEquals(0, assertFailsWith<ApiError> { api.deleteAccount { "t" } }.status)
    }
}
