// What the phone should be holding for a board, and what should ring while the app is open. Pure, so both are tested.
package com.techomato.dailyboard.data

import kotlinx.datetime.LocalDate

/** One reminder. ring: the app also rings it itself while open. loud: the alarm tone on the alarm channel, else a chime. exact: must arrive on the minute. */
data class Planned(val at: Long, val title: String, val body: String, val ring: Boolean = false, val loud: Boolean = false, val exact: Boolean = false)

private val Clock = Regex("\\d{2}:\\d{2}")
private const val DAY = 86_400_000L

/** When a one-time alarm is due: the first time its clock comes round after it was switched on. */
private fun onceDue(a: Alarm, now: Long): Long {
    val armed = a.armed?.takeIf { it.t == a.t }?.at ?: now
    val day = localOf(armed).date
    val due = at(day.key(), a.t).millis()
    return if (due > armed) due else at(day.plusDays(1).key(), a.t).millis()
}

/** The soonest [limit] reminders after [now]. Only one-time entries: the phone plans again after each one, so repeats never run out. */
fun State.plan(now: Long = nowMillis(), limit: Int = 100): List<Planned> {
    val out = mutableListOf<Planned>()
    val today = localOf(now).date
    fun days(n: Int): List<LocalDate> = (0 until n).map { today.plusDays(it) }
    fun add(time: Long, title: String, body: String, ring: Boolean = false, loud: Boolean = false, exact: Boolean = ring) {
        if (time > now) out.add(Planned(time, title, body, ring, loud, exact))
    }
    fun nine(k: String, back: Int = 0) = at(fromKey(k).plusDays(-back).key(), "09:00").millis() // morning reminders go out at 09:00
    fun on(k: String) = notif[k] != false

    alarms.filter { it.on != 0 }.forEach { a ->
        val title = a.label.ifEmpty { "Alarm" }
        if (a.days.isEmpty()) add(onceDue(a, now), title, "Alarm ${a.t}", ring = true, loud = true)
        else days(8).filter { it.dayOfWeek.ordinal in a.days }.forEach { add(at(it.key(), a.t).millis(), title, "Alarm ${a.t}", ring = true, loud = true) }
    }
    snz.forEach { add(it.at, it.item.title, "Snoozed", ring = true, loud = it.item.kind == "alarm") }
    if (alerts.on != 0) {
        (events + days(14).flatMap { repeatsOn(it.key()) }).forEach { e ->
            if (e.time.isEmpty() || (e.tid != null && (taskOf(e)?.x ?: 0) != 0)) return@forEach
            val start = at(e.d, e.time).millis()
            add(start - alerts.lead * 60_000L, e.t, "Starts in ${alerts.lead} min", ring = true)
            add(start, e.t, "Starting now", ring = true)
        }
    }
    dates.forEach { x ->
        val next = nextOcc(x)
        if (daysTo(x) <= 365) add(nine(next, x.rem), x.n, if (x.rem != 0) "In ${x.rem} day${if (x.rem > 1) "s" else ""} ($next)" else "Today")
    }
    if (on("habits")) habits.filter { Clock.matches(it.rt) }.forEach { h -> days(14).forEach { add(at(it.key(), h.rt).millis(), h.n, "Habit reminder") } }
    if (on("bills")) bills.forEach { b ->
        for (off in 0..1) { // this month and next
            val month = today.monthNo - 1 + off
            val year = today.year + month / 12
            val m = month % 12 + 1
            val due = LocalDate(year, m, b.day.coerceIn(1, monthLength(year, m))).key()
            if (b.paid == due.take(7)) continue
            add(nine(due, 1), b.n, "${money(this, b.a)} due tomorrow")
            add(nine(due), b.n, "${money(this, b.a)} due today")
        }
    }
    if (on("tasks")) allTasks().filter { it.x == 0 && it.due.isNotEmpty() && !(it.cal == "1" && it.time.isNotEmpty()) }.forEach { add(nine(it.due), it.t, "Task due today") }
    if (on("subs")) subs.filter { it.act != 0 && it.next.isNotEmpty() }.forEach { add(nine(it.next, 1), it.n, "Renews tomorrow, ${money(this, it.a)}") }
    if (on("docs")) docs.filter { it.exp.isNotEmpty() }.forEach { d ->
        val early = nine(d.exp, d.lead)
        val end = nine(d.exp)
        val seen = d.seen
        val late = if (!seen.isNullOrEmpty() && early <= nine(seen)) nine(seen, -1) else null // added inside the lead window: remind once the next morning
        if (early > now) add(early, d.n, "Expires in ${d.lead} days")
        else if (late != null && late < end) add(late, d.n, "Expires in ${(end - late + DAY / 2) / DAY} days")
        add(end, d.n, "Expires today")
    }
    // one entry per dose, not repeating, so a ticked dose does not ring
    if (on("meds")) meds.filter { it.act != 0 }.forEach { m ->
        listOf(m.t1, m.t2, m.t3).filter { Clock.matches(it) }.distinct().forEach { t ->
            days(7).map { it.key() }.filter { m.taken[it]?.contains(t) != true }.forEach { k ->
                add(at(k, t).millis(), m.n, if (m.dose.isNotEmpty()) "Take ${m.dose}" else "Time for your medicine", loud = true, exact = true)
            }
        }
    }
    if (on("notes")) notes.filter { it.st == "on" && it.rem.isNotEmpty() }.forEach { add(nine(it.rem), ntitle(it), "Note reminder") }
    return out.sortedBy { it.at }.take(limit)
}

/** keys: what has now fired and must not fire again. off: one-time alarms to switch off. stale: old keys to forget. */
data class Ringing(val items: List<RingItem>, val keys: List<String>, val off: List<Long>, val stale: List<String>)

/** What has to ring on screen at [now], or null when nothing changes. Apply it with [rang]. */
fun State.ringing(now: Long = nowMillis()): Ringing? {
    val today = localOf(now).date
    val day = today.key()
    val items = mutableListOf<RingItem>()
    val keys = mutableListOf<String>()
    val off = mutableListOf<Long>()
    fun once(key: String, item: RingItem) = (key !in fired && key !in keys).also { if (it) { keys.add(key); items.add(item) } }

    alarms.forEach { a ->
        if (a.on == 0 || (a.days.isNotEmpty() && today.dayOfWeek.ordinal !in a.days)) return@forEach
        val late = now - at(day, a.t).millis()
        if (late in 0 until 120_000 && once("a${a.id}$day${a.t}", RingItem("alarm", a.label.ifEmpty { "Alarm" }, a.t, snooze = a.snooze)) && a.days.isEmpty()) off.add(a.id)
    }
    if (alerts.on != 0) (eventsOn(day) + eventsOn(today.plusDays(1).key())).forEach { e ->
        if (e.time.isEmpty() || (e.tid != null && (taskOf(e)?.x ?: 0) != 0)) return@forEach
        val start = at(e.d, e.time).millis()
        val base = "e${e.id}${e.d}${e.time}"
        if (now >= start - alerts.lead * 60_000L && now < start) once(base + "p", RingItem("event", e.t, e.time, pre = maxOf(1L, (start - now + 59_999) / 60_000).toInt(), snooze = 5))
        if (now >= start && now - start < 120_000) once(base + "n", RingItem("event", e.t, e.time, pre = 0, snooze = 5))
    }
    items.addAll(snz.filter { it.at <= now }.map { it.item })
    val old = today.plusDays(-3).key()
    val stale = fired.filter { it.value < old }.keys.toList()
    return if (items.isEmpty() && stale.isEmpty()) null else Ringing(items, keys, off, stale)
}

fun State.rang(r: Ringing, now: Long = nowMillis()) {
    val day = localOf(now).date.key()
    r.keys.forEach { fired[it] = day }
    alarms.forEach { if (it.id in r.off) it.on = 0 } // a one-time alarm switches itself off
    snz.removeAll { it.at <= now }
    r.stale.forEach { fired.remove(it) }
}
