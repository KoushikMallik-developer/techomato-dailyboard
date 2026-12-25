package com.techomato.dailyboard.widgets

import kotlinx.datetime.LocalDate
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.techomato.dailyboard.data.*
import com.techomato.dailyboard.theme.LocalColors
import com.techomato.dailyboard.theme.Size
import com.techomato.dailyboard.ui.*

@Composable
fun EvRow(e: CalEvent, showDate: Boolean = false) {
    val s = board
    val ui = ui
    val t = if (e.tid != null) s.taskOf(e) else null
    val done = t != null && t.x != 0
    ListRow(
        e.t, (if (showDate) dayLabel(e.d) + " · " else "") + e.time.ifEmpty { "All day" } + (if (t != null) " · Task" else "") + (if (!e.rep.isNullOrEmpty()) " · Repeats" else ""),
        { ui.openSheet("event", id = e.id) }, done,
    ) { Tag(if (done) "Done" else e.cat, if (done) "ok" else if (e.cat == "Office") "b" else "") }
}

@Composable
fun CalendarCard() {
    val s = board
    val now = rememberNow()
    val t = todayKey()
    val next = s.eventsBetween(t, 90).take(3)
    Card("Calendar", "${s.eventsOn(t).count { !ended(it, now) }} today") {
        if (next.isEmpty()) Empty("Nothing coming up.")
        next.forEach { key(it.id, it.d) { EvRow(it, showDate = true) } }
    }
}

private val Views = listOf("day" to "Day", "week" to "Week", "month" to "Month", "agenda" to "Agenda")
private fun short(k: String) = fromKey(k).let { it.said("dMMM", "${it.day} ${it.monthName.take(3)}") }

private class Row2(val key: String, val node: @Composable () -> Unit)

@Composable
fun CalendarPage() {
    val c = LocalColors.current
    val s = board
    val ui = ui
    val today = todayKey()
    val view = ui.cview
    val day = ui.day
    val year = ui.calYear
    val month = ui.calMonth
    fun go(k: String) { val d = fromKey(k); ui.day = k; ui.calYear = d.year; ui.calMonth = d.monthNo }
    fun step(by: Int) {
        if (view != "month") { go(fromKey(ui.day).plusDays(by * if (view == "week") 7 else 1).key()); return }
        val m = ui.calMonth + by
        ui.calMonth = if (m < 1) 12 else if (m > 12) 1 else m
        ui.calYear += if (m < 1) -1 else if (m > 12) 1 else 0
    }
    val monday = fromKey(day).let { it.plusDays(-it.dayOfWeek.ordinal) }
    val week = (0..6).map { monday.plusDays(it).key() }
    val timeline = view == "day" || view == "week"
    val grid = if (view == "day") listOf(day) else week
    val title = when (view) {
        "month" -> LocalDate(year, month, 1).said("MMMMy", "${MonthNames[month - 1]} $year")
        "week" -> "${short(week[0])} to ${fromKey(week[6]).let { it.said("dMMMy", "${short(week[6])} ${it.year}") }}"
        else -> fromKey(day).let { it.said("EEEEdMMMMy", "${it.weekdayName}, ${it.day} ${it.monthName} ${it.year}") }
    }

    val items = mutableListOf<Row2>()
    fun add(key: String, node: @Composable () -> Unit) { items.add(Row2(key, node)) }
    fun info(key: String, t: String, sub: String, tag: String, tone: String = "b", open: (() -> Unit)? = null) = add(key) { ListRow(t, sub, open) { Tag(tag, tone) } }
    // on the hour grid, timed events sit in the grid; the list keeps what has no time
    s.eventsOn(day).filter { !timeline || it.time.isEmpty() }.sortedWith(evOrder).forEach { e -> add("e${e.id}${e.d}") { EvRow(e) } }
    s.learn.filter { it.due == day && it.st == "active" }.forEach { l -> info("l${l.id}", "Finish: ${l.t}", "", "Learning") { ui.openSheet("learn", id = l.id) } }
    s.proj.filter { it.st != "done" }.forEach { x ->
        fun row(k: String, l: String, t: String) = info("p${x.id}$k", "$l: $t", x.t, "Project") { ui.openProject(x.id) }
        if (x.due == day) row("t", "Target", x.t)
        x.ms.forEach { if (it.x == 0 && it.due == day) row("m${it.id}", "Milestone", it.t) }
        x.tasks.forEach { if (it.x == 0 && it.due == day) row("k${it.id}", "Task", it.t) }
    }
    s.notes.filter { it.rem == day && it.st == "on" }.forEach { n -> info("n${n.id}", "Note: ${ntitle(n)}", "", "Reminder") { ui.openNote(n.id) } }
    s.watch.filter { it.plan == day && it.st != "done" }.forEach { w ->
        info("w${w.id}", "Watch: ${w.t}", (if (w.type == "Series") "Web series" else "Movie") + if (w.plat.isNotEmpty()) " · ${w.plat}" else "", "Watchlist") { ui.openSheet("watch", id = w.id) }
    }
    s.datesOn(day).forEach { x -> info("d${x.id}", x.n, "${if (x.kind == "Other") "Yearly" else x.kind} · ${dateLabel(x, day.take(4).toInt())}", "Yearly", "ok") { ui.openSheet("date", id = x.id) } }
    s.allTasks().filter { t -> t.x == 0 && t.due == day && s.events.none { it.tid == t.id } }.forEach { t -> add("t${t.id}") { ListRow(t.t, "Task due") { PrioTag(t.p) } } }
    s.bills.filter { billDue(it) == day && it.paid != today.take(7) }.forEach { b -> info("b${b.id}", b.n, money(s, b.a) + " due", "Bill", "m") }

    Card {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).press(label = "Previous") { step(-1) }, Alignment.Center) { Icon("chevron-back") }
            T(title, Modifier.weight(1f), weight = FontWeight.Bold, align = TextAlign.Center, lines = 2)
            Box(Modifier.size(44.dp).press(label = "Next") { step(1) }, Alignment.Center) { Icon("chevron-forward") }
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Seg(view, Views, { ui.cview = it }, Modifier.weight(1f))
            Btn("Today", { go(today) }, ghost = true, small = true)
        }
    }
    if (timeline) Card {
        TimeGrid(
            grid, grid.associateWith { s.eventsOn(it) }, selected = day, onDay = ::go,
            faded = { e -> e.tid != null && (s.taskOf(e)?.x ?: 0) != 0 },
            onEvent = { ui.openSheet("event", id = it) },
            onSlot = { k, time -> ui.day = k; ui.slot = time; ui.openSheet("event") },
        )
    }
    if (view == "month") Card {
        val cells = MutableList<Int?>(fromKey("$year-${pad(month)}-01").dayOfWeek.ordinal) { null }
        cells.addAll(1..monthLength(year, month))
        while (cells.size % 7 != 0) cells.add(null)
        Row(Modifier.fillMaxWidth()) { listOf("M", "T", "W", "T", "F", "S", "S").forEach { T(it, Modifier.weight(1f).padding(bottom = 2.dp), size = Size.xs, weight = FontWeight.SemiBold, color = c.muted, align = TextAlign.Center) } }
        cells.chunked(7).forEach { row ->
            Row(Modifier.fillMaxWidth()) {
                row.forEach { d ->
                    if (d == null) Spacer(Modifier.weight(1f).height(44.dp)) else {
                        val k = "$year-${pad(month)}-${pad(d)}"
                        val on = k == day
                        val isToday = k == today
                        val has = s.marks(k)
                        Box(Modifier.weight(1f).height(44.dp).press(label = dayLabel(k) + if (has) ", has items" else "") { ui.day = k }.semantics { selected = on }, Alignment.Center) {
                            Box(
                                Modifier.size(40.dp).clip(RoundedCornerShape(8.dp)).background(if (on) c.brand else Color.Transparent)
                                    .border(1.5.dp, if (isToday && !on) c.brand else Color.Transparent, RoundedCornerShape(8.dp)),
                                Alignment.Center,
                            ) {
                                T("$d", size = Size.md, weight = if (isToday) FontWeight.Bold else FontWeight.Normal, color = if (on) c.brandInk else if (isToday) c.brandDeep else c.ink)
                                if (has) Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 5.dp).size(4.dp).clip(CircleShape).background(if (on) c.brandInk else c.brand))
                            }
                        }
                    }
                }
            }
        }
    }
    if (!timeline || items.isNotEmpty()) Card(if (timeline) "All day and other" else dayLabel(day), if (timeline) dayLabel(day) else "agenda") {
        if (items.isEmpty()) Empty("Nothing planned. Tap Add to schedule something.")
        items.forEach { key(it.key) { it.node() } }
    }
    Note(if (s.alerts.on != 0) "Events with a time ring 15 minutes before and at the start. Tap an empty hour to add an event." else "Event alerts are off. Turn them on in Alarms.")
    if (!timeline) {
        val up = s.eventsBetween(fromKey(day).plusDays(1).key(), 14)
        if (up.isNotEmpty()) Card("Next 14 days") { up.forEach { key(it.id, it.d) { EvRow(it, showDate = true) } } }
    }
}

/* ---------------- Alarms ---------------- */
@Composable
private fun AlarmRows(rows: List<Alarm>) {
    val store = store
    val ui = ui
    val c = LocalColors.current
    rows.forEach { a ->
        key(a.id) {
            Row(Modifier.fillMaxWidth().alpha(if (a.on != 0) 1f else 0.55f).heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).press { ui.openSheet("alarm", id = a.id) }) {
                    T(a.t, size = Size.xxl, weight = FontWeight.Bold)
                    T("${a.label.ifEmpty { "Alarm" }} · ${dayTxt(a.days)}", size = Size.xs, color = c.muted)
                }
                Toggle(a.on != 0, { v -> store.update { alarms.find { it.id == a.id }?.on = if (v) 1 else 0 } }, "${a.label.ifEmpty { "Alarm" }} at ${a.t}")
            }
        }
    }
}


@Composable
fun AlarmsCard() {
    val s = board
    val now = rememberNow()
    val next = s.nextAlarm(now)
    val list = s.alarms.sortedBy { it.t }
    Card("Alarms", if (next != null) "Next in " + untilTxt(next.t.millis() - nowMillis()) else "None on") {
        if (list.isEmpty()) Empty("No alarms yet.") else AlarmRows(list.take(3))
        if (list.size > 3) MoreLink("alarms", list.size - 3)
    }
}

@Composable
fun AlarmsPage() {
    val s = board
    val store = store
    val ui = ui
    val c = LocalColors.current
    val now = rememberNow()
    val next = s.nextAlarm(now)
    val list = s.alarms.sortedBy { it.t }
    val lead = s.alerts.lead * 60_000L
    val up = s.events.filter { it.time.isNotEmpty() }.map { it to at(it.d, it.time) }
        .filter { (e, start) -> start > now && !(e.tid != null && (s.taskOf(e)?.x ?: 0) != 0) }.sortedBy { it.second }.take(5)

    Stats(listOf("${s.alarms.count { it.on != 0 }}" to "Alarms on", (next?.a?.t ?: "–") to "Next alarm", (next?.let { untilTxt(it.t.millis() - nowMillis()) } ?: "–") to "Rings in"))
    Card("Your alarms", "tap a time to edit") { if (list.isEmpty()) Empty("No alarms yet. Tap Add.") else AlarmRows(list) }
    Card("Calendar event alerts") {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { T("Ring for every calendar event"); T("Before the start and at the start time", size = Size.xs, color = c.muted) }
            Toggle(s.alerts.on != 0, { v -> store.update { alerts.on = if (v) 1 else 0 } }, "Event alerts")
        }
        T("Rings 15 minutes before the start and again at the start time.", Modifier.padding(top = 12.dp), size = Size.xs, color = c.muted)
        Column(Modifier.padding(top = 12.dp)) {
            if (s.alerts.on == 0) Empty("Alerts are off.") else if (up.isEmpty()) Empty("No upcoming events with a time.") else {
                T("Next alerts", weight = FontWeight.SemiBold)
                up.forEach { (e, start) -> key(e.id) { ListRow(e.t, dayLabel(e.d)) { Tag("${hm(localOf(start.millis() - lead))} and ${e.time}") } } }
            }
        }
        Note("All-day events have no start time, so they do not ring. Done tasks linked to an event stay quiet.")
    }
    Card("Try it") {
        Chips {
            Btn("Ring an alarm now", { ui.ring.add(RingItem("alarm", "Test alarm", hm(now()), snooze = 5)) })
            Btn("Test an event alert", { ui.ring.add(RingItem("event", "Team standup", hm(localOf(nowMillis() + 15 * 60_000)), pre = 15, snooze = 5)) }, ghost = true)
        }
        Column(Modifier.padding(top = 12.dp)) {
            val reminders = store.reminders
            Note("While the app is open, alarms ring with a full-screen card and vibration. " + if (reminders != null) "When it is closed, they arrive as phone notifications." else "Notifications are not available on the web.")
            if (reminders != null) {
                if (rememberPolled { reminders.allowed() }) Note("Notifications are allowed. Alarms, event alerts and yearly dates are scheduled on this phone.")
                else Btn("Allow notifications", { reminders.allow() }, Modifier.padding(top = 8.dp), ghost = true)
            }
        }
    }
}
