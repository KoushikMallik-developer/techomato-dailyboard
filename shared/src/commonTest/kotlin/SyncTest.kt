import com.techomato.dailyboard.data.*
import com.techomato.dailyboard.sync.*
import kotlinx.coroutines.test.runTest
import kotlin.test.*

/** Ported from scripts/check-records.ts: the fake server follows the same rules as techomato-dailyboard-api. */
private class FakeServer : Server {
    var ver = 0L
    var purged = 0L
    var pulls = 0
    var failOn = 0 // the pull with this number fails, as when the signal drops
    var cap = Int.MAX_VALUE // items the account may hold
    val recs = LinkedHashMap<String, Remote>()
    override suspend fun pull(since: Long, limit: Int, full: Boolean): Page {
        pulls++
        if (pulls == failOn) error("no signal")
        var from = since
        var reset = false
        if (from > 0 && !full && from < purged) { reset = true; from = 0 }
        val all = recs.values.filter { it.ver > from && !(from == 0L && it.del) }.sortedBy { it.ver }
        val page = all.take(limit)
        return Page(page, page.lastOrNull()?.ver ?: from, all.size > limit, reset)
    }
    override suspend fun push(device: String, changes: List<Change>): PushResult {
        if (recs.size + changes.count { recs[it.col + "/" + it.id] == null } > cap) error("limit") // like the server: a group with new items past the cap is refused whole
        val applied = mutableListOf<Applied>()
        val conflicts = mutableListOf<Remote>()
        for (c in changes) {
            val k = c.col + "/" + c.id
            val old = recs[k]
            if (old != null && old.ver != c.base) {
                if (old.del == c.del && (c.del || stable(old.data!!) == stable(c.data!!))) applied.add(Applied(c.col, c.id, old.ver)) else conflicts.add(old)
                continue
            }
            ver++
            recs[k] = Remote(c.col, c.id, ver, if (c.del) null else c.data, c.del)
            applied.add(Applied(c.col, c.id, ver))
        }
        return PushResult(applied, conflicts)
    }
    fun purge() { recs.entries.removeAll { (_, r) -> if (r.del) { purged = maxOf(purged, r.ver); true } else false } }
}

private class MemStore : Storage {
    val rows = LinkedHashMap<String, Row>()
    val kv = HashMap<String, String>()
    override fun load() = rows.values.toList() to kv.toMap()
    override fun write(rows: List<Row>, removed: List<String>, kv: Map<String, String?>) {
        rows.forEach { this.rows[it.k] = it }
        removed.forEach { this.rows.remove(it) }
        kv.forEach { (k, v) -> if (v == null) this.kv.remove(k) else this.kv[k] = v }
    }
    override fun wipe() { rows.clear(); kv.clear() }
}

private class Phone(val name: String, var server: FakeServer) {
    val disk = MemStore()
    var engine: Engine
    var state: State
    init { val o = Engine.open(disk); engine = o.first; state = o.second }
    fun edit(f: (State) -> Unit) { val s = state.deepCopy(); f(s); state = s; engine.save(s) }
    fun signIn(uid: String) { engine.attach(uid, state)?.let { state = it } }
    suspend fun sync() { if (engine.sync(server, name)) state = engine.absorb(state) }
    fun ids() = state.notes.map { it.id }.sorted()
    fun note(id: Long) = state.notes.find { it.id == id }
}

private fun note(id: Long, t: String) = Note(id = id, t = t, m = 1)

class SyncTest {
    @Test fun theServersSpellingOfANumberIsNotAChange() {
        val mine = toRecords(State(budget = 10000000.0)).getValue("meta/budget")
        assertEquals(mine, stable(parse("10000000.0")))
        assertEquals(stable(parse("[1.0E-5,12345678.5,true,null]")), stable(parse("[0.00001,1.23456785E7,true,null]")))
    }

    @Test fun entriesAddedOnTwoDevicesAreBothKept() {
        fun goal(cur: Int, vararg log: Int) = parse("""{"id":1,"cur":$cur,"log":[${log.joinToString(",") { """{"d":"2026-01-01","v":$it}""" }}]}""")
        assertEquals(stable(goal(18, 1, 3, 5)), stable(merge3(goal(10, 1), goal(15, 1, 5), goal(13, 1, 3))))
        assertEquals(stable(goal(18, 1, 5, 3)), stable(merge3(goal(10, 1), goal(15, 1, 5), goal(18, 1, 5, 3)))) // already merged
        fun list(vararg t: String) = parse(t.joinToString(",", "[", "]") { """{"t":"$it","x":0}""" })
        assertEquals(stable(list("a2", "b", "b")), stable(merge3(list("a", "b"), list("a2", "b"), list("a", "b", "b"))))
    }

    @Test fun equalAmountsFromTwoDevicesBothCount() {
        fun goal(cur: Int, vararg ids: Int) = parse("""{"id":1,"cur":$cur,"log":[${ids.joinToString(",") { """{"d":"2026-01-01","v":5,"id":$it}""" }}]}""")
        assertEquals(stable(goal(20, 2, 1)), stable(merge3(goal(10), goal(15, 1), goal(15, 2)))) // same amount, same day
        fun course(done: Int, st: String, f: String, vararg log: String) = parse("""{"id":1,"total":10,"done":$done,"st":"$st"$f,"log":[${log.joinToString(",")}]}""")
        val a = """{"d":"2026-01-02","v":1,"id":1}"""
        val b = """{"d":"2026-01-03","v":1,"id":2}"""
        assertEquals(stable(course(10, "done", ""","f":"2026-01-03"""", b, a)), stable(merge3(course(8, "active", ""), course(9, "active", "", a), course(9, "active", "", b))))
        fun water(n: Int) = parse("""{"water":{"2026-01-01":$n},"sleep":{}}""")
        assertEquals(stable(water(6)), stable(merge3(water(2), water(3), water(6))))
        assertEquals(stable(water(1)), stable(merge3(water(2), water(1), water(2)))) // one side removing a glass still counts
    }

    @Test fun recordsRoundTrip() {
        val s = State(name = "Koushik").apply { notes.add(note(5, "b")); notes.add(note(3, "a")) }
        val back = fromRecords(toRecords(s), kotlinx.serialization.json.JsonObject(toJson(s).filterKeys { it in LocalOnly }))!!
        assertEquals(stable(toJson(s)), stable(toJson(back)))
        assertEquals(listOf(5L, 3L), back.notes.map { it.id })
        assertNull(fromRecords(emptyMap()))
        val r = toRecords(s).apply { this["notes/9"] = "{bad"; this["notes/7"] = stable(parse("""{"id":7,"t":"lost place"}""")) }
        assertEquals(listOf(5L, 3L, 7L), fromRecords(r)!!.notes.map { it.id })
    }

    @Test fun merging() {
        fun m(b: String, l: String, r: String) = stable(merge3(parse(b), parse(l), parse(r)))
        fun j(x: String) = stable(parse(x))
        assertEquals(j("""{"t":"A","b":"X"}"""), m("""{"t":"a","b":"x"}""", """{"t":"A","b":"x"}""", """{"t":"a","b":"X"}"""))
        assertEquals(j("""{"t":"L"}"""), m("""{"t":"a"}""", """{"t":"L"}""", """{"t":"R"}"""))
        assertEquals(j("""["b","d","c"]"""), m("""["a","b"]""", """["a","b","c"]""", """["b","d"]"""))
        assertEquals(j("""{"k":1,"y":3}"""), m("""{"k":1,"z":2}""", """{"k":1}""", """{"k":1,"z":2,"y":3}"""))
        assertEquals(
            j("""[{"id":1,"x":1},{"id":2,"x":1},{"id":3,"x":0}]"""),
            m("""[{"id":1,"x":0},{"id":2,"x":0}]""", """[{"id":1,"x":1},{"id":2,"x":0}]""", """[{"id":1,"x":0},{"id":2,"x":1},{"id":3,"x":0}]"""),
        )
        assertEquals(1_000_000_000L, idBlock(0.0))
    }

    @Test fun twoDevices() = runTest {
        val srv = FakeServer()
        val a = Phone("A", srv)
        a.edit { it.notes.add(note(11, "made before sign-in")) }
        assertTrue(a.state.nid >= 1_000_000_000L)
        a.signIn("u1")
        a.edit { it.notes.add(note(it.newId(), "first")); it.name = "Koushik M" }
        a.sync()
        assertEquals(0, a.engine.pending())

        val b = Phone("B", srv)
        b.signIn("u1"); b.sync()
        assertEquals("Koushik M", b.state.name, "account settings win over a new device's defaults")
        assertEquals(a.ids(), b.ids())

        val id = a.state.notes.first { it.t == "first" }.id
        a.edit { s -> s.notes.first { it.id == id }.t = "title from A" }
        b.edit { s -> s.notes.first { it.id == id }.body = "body from B" }
        a.sync(); b.sync(); a.sync()
        for (p in listOf(a, b)) { assertEquals("title from A", p.note(id)?.t); assertEquals("body from B", p.note(id)?.body) }

        a.edit { s -> s.notes.removeAll { it.id == id } }
        b.edit { s -> s.notes.first { it.id == id }.t = "still needed" }
        a.sync(); b.sync(); a.sync()
        assertEquals("still needed", a.note(id)?.t)
        b.edit { s -> s.notes.removeAll { it.id == id } }
        b.sync(); a.sync()
        assertNull(a.note(id))

        assertEquals(stable(toJson(a.state).getValue("notes")), stable(toJson(Engine.open(a.disk).second).getValue("notes")), "board rebuilt after a restart")

        // the server cleaned up a delete this device never saw
        val c = Phone("C", srv); c.signIn("u1"); c.sync()
        a.edit { s -> s.notes.removeAll { it.id == 11L } }
        a.sync(); srv.purge()
        c.edit { it.notes.add(note(it.newId(), "offline note")) }
        c.sync(); a.sync()
        assertNull(c.note(11))
        assertTrue(a.state.notes.any { it.t == "offline note" })

        c.signIn("u2")
        assertTrue(c.state.notes.isEmpty())
        assertTrue(load(c.engine.get("before:u1")).notes.isNotEmpty())
        val other = FakeServer(); c.server = other; c.sync()
        assertTrue(other.recs.values.none { it.col == "notes" })
        c.engine.wipe()
        assertTrue(c.disk.rows.isEmpty())
    }

    @Test fun aBadValueNeverDeletesData() = runTest {
        val srv = FakeServer()
        val a = Phone("A", srv); a.signIn("u1")
        a.edit { it.learn.add(Learn(id = 1, t = "good")); it.learn.add(Learn(id = 2, t = "typed", log = mutableListOf(LearnLog("2026-01-01", 1.0, 30)))); it.notes.add(note(3, "n")) }
        a.sync()
        fun spoil(k: String, f: (String) -> String) = a.disk.rows.getValue(k).let { r -> a.disk.rows[k] = r.copy(json = f(r.json!!)) }
        spoil("learn/2") { it.replace("\"m\":30", "\"m\":30.5") } // a fraction is rounded
        spoil("notes/3") { it.replace("\"m\":1", "\"m\":[]") } // this one cannot be read at all
        val b = Phone("A", srv); a.disk.rows.values.forEach { b.disk.rows[it.k] = it }; b.disk.kv.putAll(a.disk.kv)
        val opened = Engine.open(b.disk)
        assertEquals(listOf("good", "typed"), opened.second.learn.map { it.t })
        assertEquals(31, opened.second.learn[1].log[0].m)
        opened.first.save(opened.second)
        opened.first.absorb(opened.second)
        assertNotNull(b.disk.rows.getValue("notes/3").json, "unreadable is not deleted")
        assertFalse(b.disk.rows.getValue("notes/3").dirty)
    }

    @Test fun twoBrowserTabs() {
        val disk = object : Storage by MemStore() { override val sharedByTabs get() = true }
        val (ea, a) = Engine.open(disk)
        val (eb, b) = Engine.open(disk)
        a.notes.add(note(a.newId(), "from tab A")); ea.save(a)
        b.notes.add(note(b.newId(), "from tab B")); eb.save(b)
        assertEquals(setOf("from tab A", "from tab B"), Engine.open(disk).second.notes.map { it.t }.toSet())
    }

    @Test fun aTabLeftOnTheOldAccountWritesNothing() {
        var reloads = 0
        val mem = MemStore()
        val disk = object : Storage by mem {
            override val sharedByTabs get() = true
            override fun stored(key: String) = mem.kv[key]
            override fun reload() { reloads++ }
        }
        val (ea, a) = Engine.open(disk)
        ea.attach("u1", a); a.notes.add(note(a.newId(), "private")); ea.save(a)
        val (eb, b) = Engine.open(disk)
        ea.attach("u2", a)
        b.notes[0].body = "typed after the switch"; eb.save(b)
        assertEquals(1, reloads)
        assertTrue(Engine.open(disk).second.notes.isEmpty())
    }

    @Test fun nothingIsRemovedWhenTheCopyDoesNotFit() {
        val full = object : Storage by MemStore() { override fun keep(key: String, value: String) = false }
        val (e, s) = Engine.open(full)
        e.attach("u1", s); s.notes.add(note(s.newId(), "mine")); e.save(s)
        assertFailsWith<NotKept> { e.attach("u2", s) }
        assertEquals(listOf("mine"), Engine.open(full).second.notes.map { it.t })
    }

    /** The bug the Expo app has: over one page of items plus a cleaned-up delete must still load in full. */
    @Test fun bigBoardLoadsAfterCleanup() = runTest {
        val srv = FakeServer()
        val a = Phone("A", srv); a.signIn("u1")
        a.edit { s -> repeat(700) { s.notes.add(note(it + 1L, "n$it")) } }
        a.sync()
        a.edit { s -> s.notes.removeAll { it.id == 700L } }
        a.sync(); srv.purge()
        val b = Phone("B", srv); b.signIn("u1")
        srv.pulls = 0
        b.sync()
        assertEquals(699, b.state.notes.size)
        assertEquals(2, srv.pulls)
    }

    /** A phone away past the clean-up that loses signal between two pages of its rebuild must still learn what was deleted. */
    @Test fun aRebuildThatStopsHalfwayStartsAgain() = runTest {
        val srv = FakeServer()
        val a = Phone("A", srv); a.signIn("u1")
        a.edit { s -> repeat(700) { s.notes.add(note(it + 1L, "n$it")) } }
        a.sync()
        val b = Phone("B", srv); b.signIn("u1"); b.sync()
        a.edit { s -> s.notes.removeAll { it.id == 700L } }
        a.sync()
        a.edit { s -> s.notes.forEach { it.t += "!" } } // every kept note now sits above the delete in version order, so page 1 reaches past the clean-up point
        a.sync(); srv.purge()
        srv.pulls = 0; srv.failOn = 2
        assertTrue(runCatching { b.sync() }.isFailure)
        srv.failOn = 0
        b.sync()
        assertEquals(699, b.state.notes.size)
    }

    /** At the item limit a new item is refused, but an edit made at the same time must still reach the server. */
    @Test fun aFullAccountStillTakesEdits() = runTest {
        val srv = FakeServer()
        val a = Phone("A", srv); a.signIn("u1")
        a.edit { s -> s.notes.add(note(1, "a")) }
        a.sync()
        srv.cap = srv.recs.size
        a.edit { s -> s.notes.add(note(2, "new")); s.notes.first { it.id == 1L }.t = "a2" }
        assertTrue(runCatching { a.sync() }.isFailure)
        assertTrue("a2" in srv.recs.getValue("notes/1").data.toString())
        assertNull(srv.recs["notes/2"])
        assertEquals(1, a.engine.pending()) // only the new note waits
    }
}
