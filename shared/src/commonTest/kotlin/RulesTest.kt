import com.techomato.dailyboard.data.*
import kotlinx.datetime.LocalDateTime
import kotlin.test.*

/** Ported from scripts/check-repeat.ts. */
class RulesTest {
    @Test fun repeats() {
        assertEquals("2026-02-28", addRep("2026-01-31", "m"))
        assertEquals("2029-02-28", addRep("2028-02-29", "y"))
        assertEquals("2027-01-01", addRep("2026-12-31", "d"))
        assertEquals("2026-03-08", addRep("2026-03-01", "w"))
        assertEquals("2026-03-02", addRep("2026-03-01", "D135"))
        assertEquals("2026-03-04", addRep("2026-03-02", "D135"))
        assertEquals("2026-03-09", addRep("2026-03-06", "D135"))
        assertEquals("2026-03-09", addRep("2026-03-02", "D1"))
        assertEquals("2026-03-03", addRep("2026-03-02", "D"))
        assertEquals("2026-03-03", addRep("2026-03-02", "D9"))
        assertTrue(occursOn("D9", "2026-03-02", "2026-03-05"))
    }

    @Test fun theChosenDayOfMonthComesBack() {
        val dom = anchor("2026-01-31", null)
        val feb = addRep("2026-01-31", "m", dom)
        assertEquals("2026-02-28", feb)
        assertEquals("2026-03-31", addRep(feb, "m", anchor(feb, dom)))
        assertTrue(occursOn("m", feb, "2026-03-31", dom))
        assertEquals("2032-02-29", addRep("2031-02-28", "y", anchor("2031-02-28", 29)))
        assertEquals(15, anchor("2026-03-15", 31)) // moved by hand: the old day is forgotten
        val s = State(subs = mutableListOf(Sub(1, "x", 1.0, "m", "2020-01-31")))
        s.rollSubs()
        assertEquals(31, s.subs[0].dom)
        assertEquals(monthLength(fromKey(s.subs[0].next).year, fromKey(s.subs[0].next).monthNo), fromKey(s.subs[0].next).day)
    }

    @Test fun waterNeverUnticks() {
        val s = State(habits = mutableListOf(Habit(1, "Water the plants", done = mutableMapOf(todayKey() to 1))))
        s.syncWaterHabit()
        assertTrue(todayKey() in s.habits[0].done)
    }

    @Test fun repeatingTaskQueuesNext() {
        val s = State()
        val t = Task(id = 9001, t = "Pay rent", due = "2020-01-06", c = todayKey(), rep = "w")
        s.personal.add(t)
        s.setTaskDone(t, 1)
        val next = s.personal.first { it.id == t.nx }
        assertTrue(next.x == 0 && next.due > todayKey() && next.rep == "w")
        s.setTaskDone(t, 0)
        assertEquals(1, s.personal.size)
        assertNull(t.nx)
    }

    @Test fun calendar() {
        val s = State()
        s.events.addAll(listOf(
            CalEvent(9100, "Class", "2026-03-02", "18:00", rep = "D135"),
            CalEvent(9101, "Standup", "2026-03-02", rep = "d"),
            CalEvent(9102, "Sync", "2026-03-02", rep = "w"),
        ))
        fun names(d: String) = s.eventsOn(d).map { it.t }.sorted().joinToString(",")
        assertEquals("Class,Standup,Sync", names("2026-03-02"))
        assertEquals("Standup", names("2026-03-03"))
        assertEquals("Class,Standup", names("2026-03-04"))
        assertEquals("", names("2026-03-01"))
        assertEquals(3, s.eventsBetween("2026-03-02", 7).count { it.t == "Class" })
        val e = CalEvent(1, "x", "2026-03-02", "10:00", dur = 30)
        assertFalse(ended(e, LocalDateTime(2026, 3, 2, 10, 29)))
        assertTrue(ended(e, LocalDateTime(2026, 3, 2, 10, 30)))
        assertFalse(ended(e.copy(tid = 5), LocalDateTime(2026, 3, 2, 12, 0)))
        val lanes = layout(listOf(e.copy(id = 1, time = "09:00", dur = 60), e.copy(id = 2, time = "09:30", dur = 60), e.copy(id = 3, time = "10:00", dur = 60)))
        assertEquals(listOf(Triple(1L, 0, 2), Triple(2L, 1, 2), Triple(3L, 0, 2)), lanes.map { Triple(it.e.id, it.lane, it.n) })
    }

    @Test fun lateness() {
        val t = Task(due = "2026-03-02", cal = "1", time = "10:00")
        assertFalse(isLate(t, LocalDateTime(2026, 3, 2, 9, 59)))
        assertTrue(isLate(t, LocalDateTime(2026, 3, 2, 10, 0)))
        assertFalse(isLate(t.copy(cal = "", time = ""), LocalDateTime(2026, 3, 2, 23, 59)))
        assertTrue(isLate(t.copy(cal = "", time = ""), LocalDateTime(2026, 3, 3, 0, 1)))
    }

    @Test fun moneyAndLoad() {
        val s = State()
        assertEquals("₹12,34,567.5", money(s, 1234567.5))
        assertEquals("-$1,234,567", money(s.copy(cur = "$"), -1234567.0))
        // a field of the wrong shape falls back to empty, the rest survives
        val l = load("""{"name":"K","habits":null,"personal":"oops","watch":[{"id":1,"t":"Dune","se":"","ep":4}],"order":["habits","gone"]}""")
        assertEquals("K", l.name)
        assertTrue(l.personal.isEmpty())
        assertEquals(4, l.watch[0].ep)
        assertNull(l.watch[0].se)
        assertEquals(AllWidgets.size, l.order.size)
        assertEquals(l.encode(), load(l.encode()).encode())
        assertFails { load("not json") }
    }
}
