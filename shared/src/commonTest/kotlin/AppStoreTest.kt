import com.techomato.dailyboard.app.*
import com.techomato.dailyboard.data.Note
import com.techomato.dailyboard.sync.Row
import com.techomato.dailyboard.sync.Storage
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.*
import kotlin.test.*

private class Device : Platform {
    val secrets = HashMap<String, String>()
    var who = "a"
    var broken = false
    var pull = ""
    var keepLogin = false
    var latest = """{"versionCode":101,"versionName":"1.0.1"}"""
    override val version = 100
    val pushed = mutableListOf<String>()
    override val storage = object : Storage {
        val rows = LinkedHashMap<String, Row>()
        val kv = HashMap<String, String>()
        override fun load() = if (broken) error("disk") else rows.values.toList() to kv.toMap()
        override fun write(rows: List<Row>, removed: List<String>, kv: Map<String, String?>) {
            rows.forEach { this.rows[it.k] = it }
            removed.forEach { this.rows.remove(it) }
            kv.forEach { (k, v) -> if (v == null) this.kv.remove(k) else this.kv[k] = v }
        }
        override fun wipe() { rows.clear(); kv.clear() }
    }
    override suspend fun http(method: String, url: String, headers: Map<String, String>, body: String?) = HttpResponse(if (keepLogin && "accounts:delete" in url) 500 else 200, when {
        "latest.json" in url -> latest
        "signInWithPassword" in url -> """{"localId":"$who","email":"$who@b.c","idToken":"t","refreshToken":"r","expiresIn":"3600"}"""
        "/v1/sync" in url -> if (method == "GET") pull.ifEmpty { """{"changes":[],"cursor":1,"more":false}""" } else """{"applied":[${Regex(""""col":"([^"]+)","id":"([^"]+)"""").findAll(body!!).joinToString { """{"col":"${it.groupValues[1]}","id":"${it.groupValues[2]}","ver":1}""" }}],"conflicts":[]}"""
        else -> """{"users":[{"emailVerified":true}]}"""
    }).also { if (method == "POST" && "/v1/sync" in url) pushed.add(body!!) }
    override fun secret(key: String) = secrets[key]
    override fun setSecret(key: String, value: String?) { if (value == null) secrets.remove(key) else secrets[key] = value }
    override val google: (suspend () -> String?)? = null
    override fun watchForeground(on: (Boolean) -> Unit) {}
}

@OptIn(ExperimentalCoroutinesApi::class)
class AppStoreTest {
    @Test fun aNewerBuildIsOfferedAndCanBePutOff() = runTest {
        val device = Device()
        val store = AppStore(device, backgroundScope, apiKey = "key", apiUrl = "", siteUrl = "https://site.test/", io = UnconfinedTestDispatcher(testScheduler))
        runCurrent()
        assertEquals("1.0.1", store.newBuild?.name)
        assertEquals("https://site.test/download/", store.downloadUrl)
        store.laterUpdate(); assertNull(store.newBuild)
        store.checkUpdate(); runCurrent()
        assertNull(store.newBuild, "asked a moment ago: the automatic check waits")
        store.checkUpdate(manual = true); runCurrent()
        assertEquals("1.0.1", store.newBuild?.name, "the Settings button asks again")
        device.latest = """{"versionCode":100,"versionName":"1.0.0"}"""
        store.checkUpdate(manual = true); runCurrent()
        assertNull(store.newBuild); assertEquals("You have the latest version.", store.updateStatus)
        device.latest = "<html>not a version file</html>"
        store.checkUpdate(manual = true); runCurrent()
        assertEquals("Could not check for updates. Try again later.", store.updateStatus)
    }

    @Test fun withoutASiteAddressThereIsNoUpdateCheck() = runTest {
        val store = AppStore(Device(), backgroundScope, apiKey = "key", apiUrl = "", siteUrl = "", io = UnconfinedTestDispatcher(testScheduler))
        runCurrent()
        store.checkUpdate(manual = true); runCurrent()
        assertFalse(store.updatesOn); assertNull(store.newBuild); assertEquals("", store.updateStatus)
    }

    @Test fun withSyncOffEachAccountKeepsItsOwnBoard() = runTest {
        val device = Device()
        val store = AppStore(device, backgroundScope, apiKey = "key", apiUrl = "", io = UnconfinedTestDispatcher(testScheduler))
        fun titles() = store.state!!.notes.map { it.t }
        suspend fun signIn(who: String) { device.who = who; store.auth.signIn("$who@b.c", "secret1"); runCurrent() }
        runCurrent()

        signIn("a"); store.update { notes.add(Note(id = newId(), t = "A's note")) }; store.saveNow(); store.signOut()
        signIn("b"); assertEquals(emptyList(), titles())
        store.update { notes.add(Note(id = newId(), t = "B's note")) }; store.saveNow(); store.signOut()
        signIn("a"); assertEquals(listOf("A's note"), titles()); store.signOut()
        signIn("b"); assertEquals(listOf("B's note"), titles())

        store.reset(forget = true); runCurrent(); store.saveNow(); store.signOut()
        signIn("a"); assertEquals(listOf("A's note"), titles(), "deleting one account leaves the other's board")
    }

    @Test fun typingThatIsWaitingIsMergedWithASyncedChange() = runTest {
        val device = Device()
        val store = AppStore(device, backgroundScope, apiKey = "key", apiUrl = "https://x", io = UnconfinedTestDispatcher(testScheduler))
        runCurrent()
        device.who = "a"; store.auth.signIn("a@b.c", "secret1"); runCurrent()
        store.update { notes.add(Note(id = 5, t = "Title", body = "old")) }; store.saveNow()

        // another device rewrote the text while a new title is still being typed here
        device.pull = """{"changes":[{"col":"notes","id":"5","ver":9,"data":{"id":5,"t":"Title","body":"theirs"}}],"cursor":9,"more":false}"""
        var waiting = true
        store.beforeLeave.add { if (waiting) { waiting = false; store.update { notes.single().t = "Mine" } } }
        advanceTimeBy(61_000); runCurrent()
        assertEquals("Mine" to "theirs", store.state!!.notes.single().let { it.t to it.body })
    }

    @Test fun aLoginThatCouldNotBeDeletedSendsTheBoardAgain() = runTest {
        val device = Device()
        val store = AppStore(device, backgroundScope, apiKey = "key", apiUrl = "https://x", io = UnconfinedTestDispatcher(testScheduler))
        runCurrent()
        device.who = "a"; store.auth.signIn("a@b.c", "secret1"); runCurrent()
        store.update { notes.add(Note(id = 5, t = "Kept")) }; store.saveNow(); advanceTimeBy(61_000); runCurrent()

        device.keepLogin = true; device.pushed.clear()
        assertFails { store.deleteAccount() }; runCurrent()
        assertTrue(device.pushed.any { "Kept" in it }, "the server's copy was erased, so the note goes up again")
    }

    @Test fun unreadableStorageIsSaid() = runTest {
        val device = Device().apply { broken = true }
        val store = AppStore(device, backgroundScope, apiKey = "key", apiUrl = "", io = UnconfinedTestDispatcher(testScheduler))
        runCurrent()
        assertTrue(store.problem.startsWith("Could not read"))
    }
}
