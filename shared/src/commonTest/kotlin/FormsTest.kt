import com.techomato.dailyboard.data.*
import kotlin.test.*

private fun open(s: State, type: String, ctx: String = "", id: String = "") = Form.open(s, type, ctx, id, todayKey(), "")
private fun State.submit(type: String, ctx: String = "", id: String = "", vararg set: Pair<String, Any>) =
    open(this, type, ctx, id).let { it.save(this, it.values + set) }

class FormsTest {
    @Test fun checksInput() {
        val s = State()
        assertEquals("t" to "Task is required", s.submit("task", "personal"))
        assertEquals("a", s.submit("spend", set = arrayOf("a" to "0"))?.first)
        assertEquals("a", s.submit("spend", set = arrayOf("a" to "1e16"))?.first)
        assertEquals("d", s.submit("spend", set = arrayOf("a" to "5", "d" to "2026-02-30"))?.first)
        assertEquals("to", s.submit("trip", set = arrayOf("n" to "x", "from" to "2026-05-02", "to" to "2026-05-01"))?.first)
        assertEquals("u", s.submit("plink", "1", set = arrayOf("u" to "ftp://x"))?.first)
        assertTrue(s.spend.isEmpty() && s.trips.isEmpty())
    }

    @Test fun writesOnlyWhatWasChanged() {
        val s = State()
        assertNull(s.submit("journal", set = arrayOf("txt" to "kept", "mood" to "5")))
        assertNull(s.submit("journal")) // a second, blank entry for the same day
        assertEquals(listOf("kept" to 5), s.journal.map { it.txt to it.mood })

        assertNull(s.submit("goal", set = arrayOf("t" to "Save", "target" to "10000000")))
        val goal = s.goals.single()
        val sheet = open(s, "goal", id = goal.id.toString())
        assertEquals("10000000", sheet.values["target"])
        goal.cur = 7.0 // another device, while the sheet is open
        assertNull(sheet.save(s, sheet.values + ("t" to "Save up")))
        assertEquals("Save up" to 7.0, s.goals.single().let { it.t to it.cur })
    }

    @Test fun savesEditsAndDeletes() {
        val s = State()
        assertNull(s.submit("task", "office", set = arrayOf("t" to "Report", "cal" to "1", "time" to "10:30")))
        val task = s.office.single()
        assertEquals(todayKey(), task.due)
        val event = s.events.single()
        assertEquals("10:30", event.time)

        // editing the calendar event edits the task, deleting it takes the task off the calendar
        assertNull(s.submit("event", id = event.id.toString(), set = arrayOf("t" to "Report v2")))
        assertEquals("Report v2", s.office.single().t)
        open(s, "event", id = event.id.toString()).delete(s)
        assertEquals("", s.office.single().cal)

        assertNull(s.submit("bill", set = arrayOf("n" to "Net", "a" to "500", "day" to "40")))
        val bill = s.bills.single()
        assertEquals(31, bill.day)
        s.toggleBill(bill)
        assertNull(s.submit("bill", id = bill.id.toString(), set = arrayOf("a" to "650")))
        assertEquals(650.0, s.spend.single().a)
        open(s, "spend", id = s.spend.single().id.toString()).delete(s)
        assertEquals("", s.bills.single().paid)

        assertNull(s.submit("journal", set = arrayOf("txt" to "one")))
        assertNull(s.submit("journal", set = arrayOf("txt" to "two", "mood" to "5")))
        assertEquals(listOf("one\ntwo" to 5), s.journal.map { it.txt to it.mood })

        assertNull(s.submit("watch", set = arrayOf("t" to "Show", "st" to "done")))
        assertNull(s.watch.single().se)
        assertEquals(todayKey(), s.watch.single().f)
        assertEquals("", open(s, "watch", id = s.watch.single().id.toString()).values["se"])

        assertNull(s.submit("goal", set = arrayOf("t" to "Run", "target" to "100")))
        val goal = s.goals.single()
        assertEquals("100", open(s, "goal", id = goal.id.toString()).values["target"])
        assertNull(s.submit("glog", goal.id.toString(), set = arrayOf("v" to "2.5")))
        assertEquals(2.5, s.goals.single().cur)
    }
}
