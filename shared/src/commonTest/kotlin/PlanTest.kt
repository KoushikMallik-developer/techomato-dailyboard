import com.techomato.dailyboard.data.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PlanTest {
    private val day = todayKey()
    private val seven = at(day, "07:00").millis()

    private fun board(vararg alarms: Alarm) = State().apply { this.alarms = alarms.toMutableList() }

    @Test fun oneTimeAlarmIsNotPlannedAgainOnceItsTimeCame() {
        val s = board(Alarm(id = 1, t = "07:00", armed = Armed(seven - 60_000, "07:00")))
        assertEquals(listOf(seven), s.plan(seven - 1000).map { it.at })
        assertTrue(s.plan(seven).isEmpty()) // the phone plans again right after ringing: tomorrow must not appear
    }

    @Test fun repeatingAlarmCoversTheCominWeek() {
        val s = board(Alarm(id = 1, t = "07:00", days = mutableListOf(0, 1, 2, 3, 4, 5, 6)))
        val p = s.plan(seven)
        assertEquals(7, p.size)
        assertTrue(p.all { it.at > seven && it.loud && it.exact })
    }

    @Test fun rangAlarmDoesNotRingTwiceAndOneTimeSwitchesOff() {
        val s = board(Alarm(id = 1, t = "07:00"))
        assertNull(s.ringing(seven - 1000))
        val r = s.ringing(seven + 1000)!!
        assertEquals(listOf("07:00"), r.items.map { it.time })
        s.rang(r, seven + 1000)
        assertEquals(0, s.alarms[0].on)
        assertNull(s.ringing(seven + 2000))
    }

    @Test fun snoozeRingsOnceAtItsTime() {
        val s = State().apply { snz = mutableListOf(Snooze(seven + 300_000, RingItem(title = "Wake"))) }
        assertEquals(listOf(seven + 300_000), s.plan(seven).map { it.at })
        assertNull(s.ringing(seven))
        val r = s.ringing(seven + 300_000)!!
        s.rang(r, seven + 300_000)
        assertTrue(s.snz.isEmpty())
    }

    @Test fun aTaskMonthsAwayIsStillPlanned() {
        val s = State().apply { personal = mutableListOf(Task(id = 1, t = "Renew passport", due = dk(90))) }
        assertEquals(listOf("Renew passport"), s.plan(seven).map { it.title })
    }

    @Test fun takenDoseAndSwitchedOffKindAreLeftOut() {
        val s = State().apply { meds = mutableListOf(Med(id = 1, n = "Iron", t1 = "07:00", taken = mutableMapOf(day to mutableListOf("07:00")))) }
        assertEquals(6, s.plan(seven - 1000).size)
        s.notif["meds"] = false
        assertTrue(s.plan(seven - 1000).isEmpty())
    }
}
