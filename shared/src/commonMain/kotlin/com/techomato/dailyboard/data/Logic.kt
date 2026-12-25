// Pure rules over the board. Nothing here touches storage or the screen.
package com.techomato.dailyboard.data

import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlinx.datetime.LocalDateTime

val Moods = listOf("", "Rough", "Low", "Okay", "Good", "Great")
val Cats = listOf("Food", "Transport", "Bills", "Shopping", "Health", "Other")

/* ---------- numbers and money ---------- */
private fun group(digits: String, indian: Boolean): String {
    if (digits.length <= 3) return digits
    val head = digits.dropLast(3)
    return head.reversed().chunked(if (indian) 2 else 3).joinToString(",").reversed() + "," + digits.takeLast(3)
}
/** A number with thousands separators and up to [decimals] decimals, trailing zeros dropped. */
fun grouped(n: Double, decimals: Int = 2, indian: Boolean = false): String {
    var scale = 1L
    repeat(decimals) { scale *= 10 }
    val v = (abs(n) * scale).roundToLong()
    val frac = if (decimals == 0) "" else (v % scale).toString().padStart(decimals, '0').trimEnd('0')
    return (if (n < 0 && v != 0L) "-" else "") + group((v / scale).toString(), indian) + (if (frac.isEmpty()) "" else ".$frac")
}
fun num(n: Double) = grouped(n, 1)
fun money(s: State, n: Double): String = (if (n < 0) "-" else "") + s.cur + grouped(abs(n), 2, indian = s.cur == "₹")

fun monthKey() = todayKey().take(7)
fun agoTxt(k: String): String = daysBetween(k, todayKey()).let { if (it == 0) "today" else if (it == 1) "yesterday" else "$it days ago" }
fun dnum(k: String) = daysBetween(todayKey(), k)
fun dleft(k: String): String = dnum(k).let { if (it < 0) "${-it} days overdue" else if (it == 0) "due today" else "$it days left" }

/* ---------- habits ---------- */
data class Streak(val cur: Int, val best: Int, val rate: Int)
fun streaks(done: Map<String, Int>): Streak {
    val s = if (done.containsKey(todayKey())) 0 else 1
    var cur = 0
    while (done.containsKey(ago(s + cur))) cur++
    var best = 0
    var run = 0
    for (i in maxOf(400, cur) downTo 0) if (done.containsKey(ago(i))) { run++; if (run > best) best = run } else run = 0
    val n30 = (0 until 30).count { done.containsKey(ago(it)) }
    return Streak(cur, best, (n30 / 30.0 * 100).roundToInt())
}

/* ---------- tasks and the calendar link ---------- */
fun State.allTasks(): List<Task> = personal + office
fun State.taskList(k: String): MutableList<Task> = if (k == "office") office else personal
private fun rank(p: String) = when (p) { "h" -> 0; "m" -> 1; else -> 2 }
val openOrder: Comparator<Task> = compareBy<Task> { it.due.ifEmpty { "9999" } }.thenBy { rank(it.p) }
/** Overdue once the due date has passed, or, when the task has a time, once that time has passed. */
fun isLate(t: Task, now: LocalDateTime = now()): Boolean {
    if (t.x != 0 || t.due.isEmpty()) return false
    val today = now.date.key()
    return t.due < today || (t.due == today && t.cal == "1" && t.time.isNotEmpty() && t.time <= hm(now))
}
data class DueText(val text: String, val late: Boolean)
fun dueTxt(t: Task): DueText {
    if (t.due.isEmpty() || t.x != 0) return DueText("", false)
    val tm = if (t.cal == "1" && t.time.isNotEmpty()) " · " + t.time else ""
    val rep = if (!t.rep.isNullOrEmpty()) " · Repeats" else ""
    if (isLate(t)) return DueText("Overdue · " + dayLabel(t.due) + tm + rep, true)
    return DueText((if (t.due == todayKey()) "Due today" else "Due " + dayLabel(t.due)) + tm + rep, false)
}
/** A task shown on the calendar has a linked event (event.tid) that mirrors its title, date and time. */
fun State.syncTaskEvent(t: Task, k: String) {
    var ev = events.find { it.tid == t.id }
    if (t.cal == "1" && t.due.isNotEmpty()) {
        if (ev == null) { ev = CalEvent(id = newId(), tid = t.id); events.add(ev) }
        ev.tk = k; ev.t = t.t; ev.d = t.due; ev.time = t.time; ev.cat = if (k == "office") "Office" else "Personal"
    } else if (ev != null) events.remove(ev)
}
fun State.taskOf(e: CalEvent): Task? { val k = e.tk ?: return null; val tid = e.tid ?: return null; return taskList(k).find { it.id == tid } }
/** How a calendar event repeats; an event linked to a task repeats the way the task does. */
fun State.repOf(e: CalEvent): String? = if (e.tid != null) taskOf(e)?.rep else e.rep
/** Later occurrences of repeating events that fall on [day], each a copy dated [day]. A finished task does not repeat. */
fun State.repeatsOn(day: String): List<CalEvent> = events.mapNotNull { e ->
    val t = if (e.tid != null) taskOf(e) else null
    val rep = repOf(e)
    if (!rep.isNullOrEmpty() && !(t != null && t.x != 0) && occursOn(rep, e.d, day, if (e.tid != null) t?.dom else e.dom)) e.copy(d = day) else null
}

data class Block(val e: CalEvent, val start: Int, val end: Int, val lane: Int, val n: Int)
/** Places one day's timed events side by side where they overlap. */
fun layout(list: List<CalEvent>): List<Block> {
    val items = list.filter { it.time.isNotEmpty() }
        .map { e -> val start = minutesOf(e.time); Block(e, start, minOf(1440, start + if (e.tid != null) 30 else (e.dur ?: 60)), 0, 1) }
        .sortedWith(compareBy<Block> { it.start }.thenByDescending { it.end })
    val out = mutableListOf<Block>()
    val laneEnds = mutableListOf<Int>()
    val group = mutableListOf<Block>()
    var groupEnd = 0
    fun flush() {
        val n = group.maxOf { it.lane } + 1
        group.forEach { out.add(it.copy(n = n)) }
        group.clear(); laneEnds.clear()
    }
    for (x in items) {
        if (group.isNotEmpty() && x.start >= groupEnd) flush()
        var lane = laneEnds.indexOfFirst { it <= x.start }
        if (lane < 0) { lane = laneEnds.size; laneEnds.add(x.end) } else laneEnds[lane] = x.end
        group.add(x.copy(lane = lane))
        groupEnd = maxOf(groupEnd, x.end)
    }
    if (group.isNotEmpty()) flush()
    return out
}

/** A timed event whose end has passed. All-day and task events never end. */
fun ended(e: CalEvent, now: LocalDateTime = now()) =
    e.time.isNotEmpty() && e.tid == null && now.millis() >= at(e.d, e.time).millis() + (e.dur ?: 60) * 60_000L
val evOrder: Comparator<CalEvent> = compareBy { it.d + it.time }
fun State.eventsOn(day: String): List<CalEvent> = events.filter { it.d == day } + repeatsOn(day)
fun State.eventsBetween(from: String, days: Int): List<CalEvent> {
    val start = fromKey(from)
    return (0 until days).flatMap { eventsOn(start.plusDays(it).key()) }.sortedWith(evOrder)
}
/** Repeating events move to their next date once the day has passed. Events linked to a task follow the task instead. */
fun State.rollEvents() {
    val today = todayKey()
    events.forEach { e ->
        val rep = e.rep
        if (!rep.isNullOrEmpty() && e.tid == null && e.d < today) {
            val dom = anchor(e.d, e.dom)
            if (rep == "m" || rep == "y") e.dom = dom
            var i = 0
            while (e.d < today && i++ < 800) e.d = addRep(e.d, rep, dom)
        }
    }
}
/** A one-time alarm that rang while the app was closed is switched off once its time has passed. */
fun State.rollAlarms(now: Long = nowMillis()) {
    alarms.forEach { a ->
        if (a.on == 0 || a.days.isNotEmpty()) { a.armed = null; return@forEach }
        var armed = a.armed
        if (armed == null || armed.t != a.t) { armed = Armed(now, a.t); a.armed = armed }
        val armedDay = localOf(armed.at).date
        var due = at(armedDay.key(), a.t).millis()
        if (due <= armed.at) due = at(armedDay.plusDays(1).key(), a.t).millis()
        if (now - due > 120_000) { a.on = 0; a.armed = null }
    }
}
fun State.setTaskDone(t: Task, x: Int) {
    t.x = x; t.f = if (x != 0) todayKey() else null
    val k = if (personal.any { it === t }) "personal" else "office"
    val list = taskList(k)
    val rep = t.rep
    if (x != 0 && !rep.isNullOrEmpty() && t.due.isNotEmpty() && t.nx == null) { // repeating: finishing one queues the next
        val today = todayKey()
        val dom = anchor(t.due, t.dom)
        var due = addRep(t.due, rep, dom)
        var i = 0
        while (due <= today && i++ < 800) due = addRep(due, rep, dom)
        val next = t.copy(id = newId(), due = due, c = today, x = 0, f = null, nx = null, dom = if (rep == "m" || rep == "y") dom else null)
        list.add(0, next); t.nx = next.id
        syncTaskEvent(next, k)
    } else if (x == 0 && t.nx != null) { // reopened: drop the queued copy if it is still untouched
        val nx = list.find { it.id == t.nx }
        if (nx != null && nx.x == 0) { list.remove(nx); events.removeAll { it.tid == nx.id } }
        t.nx = null
    }
    proj.forEach { p -> p.tasks.forEach { pt -> if (pt.ptid == t.id) { pt.x = x; pt.f = t.f } } }
}

/* ---------- yearly dates ---------- */
fun occ(x: YDate, year: Int): String {
    var md = x.d.drop(5)
    if (md == "02-29" && monthLength(year, 2) != 29) md = "02-28"
    return "$year-$md"
}
fun nextOcc(x: YDate): String { val t = todayKey(); val y = t.take(4).toInt(); val k = occ(x, y); return if (k < t) occ(x, y + 1) else k }
fun daysTo(x: YDate) = dnum(nextOcc(x))
fun dateLabel(x: YDate, year: Int): String {
    val yrs = if (x.hy == "1") year - (x.d.take(4).toIntOrNull() ?: year) else 0
    if (x.kind == "Birthday") return if (yrs > 0) "Turns $yrs" else "Birthday"
    return if (yrs > 0) "$yrs ${if (yrs == 1) "year" else "years"}" else if (x.kind == "Anniversary") "Anniversary" else "Yearly"
}
fun inTxt(n: Int) = when (n) { 0 -> "Today"; 1 -> "Tomorrow"; else -> "In $n days" }
fun State.datesOn(k: String) = dates.filter { occ(it, k.take(4).toInt()) == k }

/* ---------- alarms ---------- */
val Days = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
fun dayTxt(d: List<Int>) = when {
    d.isEmpty() -> "Once"
    d.size == 7 -> "Every day"
    d == listOf(0, 1, 2, 3, 4) -> "Weekdays"
    d == listOf(5, 6) -> "Weekends"
    else -> d.joinToString(", ") { Days[it] }
}
fun untilTxt(ms: Long): String {
    val m = maxOf(1L, (ms + 30_000) / 60_000)
    if (m < 60) return "$m min"
    val h = m / 60
    return if (h < 24) "$h h" + (if (m % 60 != 0L) " ${m % 60} min" else "") else "${(h + 12) / 24} days"
}
data class NextAlarm(val t: LocalDateTime, val a: Alarm)
fun State.nextAlarm(now: LocalDateTime = now()): NextAlarm? = alarms.filter { it.on != 0 }.mapNotNull { a ->
    (0 until 8).firstNotNullOfOrNull { i ->
        val d = now.date.plusDays(i)
        if (a.days.isNotEmpty() && d.dayOfWeek.ordinal !in a.days) null else at(d.key(), a.t).takeIf { it > now }?.let { NextAlarm(it, a) }
    }
}.minByOrNull { it.t }

/* ---------- notes ---------- */
private fun nday(n: Note) = daysBetween(localOf(n.m).date.key(), todayKey())
fun nstamp(n: Note): String {
    val k = nday(n)
    val d = localOf(n.m)
    return if (k <= 0) clock(d) else if (k < 7) d.date.said("EEEE", d.date.weekdayName) else d.date.said("dMMMy", "${d.date.day} ${d.date.monthName.take(3)} ${d.date.year}")
}
fun ngroup(n: Note): String {
    val k = nday(n)
    return if (n.pin != 0) "Pinned" else if (k <= 0) "Today" else if (k == 1) "Yesterday" else if (k <= 7) "Previous 7 Days" else if (k <= 30) "Previous 30 Days"
    else localOf(n.m).date.let { it.said("MMMMy", "${it.monthName} ${it.year}") }
}
fun ntitle(n: Note) = n.t.trim().ifEmpty { "New Note" }
fun nsnip(n: Note) = n.body.lines().map { it.trim() }.firstOrNull { it.isNotEmpty() } ?: n.items.firstOrNull()?.let { "☐ " + it.t } ?: "No additional text"
fun nwords(n: Note) = (n.t + " " + n.body).split(Regex("\\s+")).count { it.isNotEmpty() }
fun State.newNote(folder: String): Note {
    val n = Note(id = newId(), lab = if (folder in nfold) folder else "Notes", m = nowMillis())
    notes.add(0, n)
    return n
}
fun State.purgeTrash() { notes.removeAll { it.st == "trash" && nowMillis() - it.tr >= 30L * 86_400_000 } }

/* ---------- projects ---------- */
val Pst = listOf("idea" to "Idea", "active" to "In progress", "hold" to "On hold", "done" to "Done")
val Pcat = listOf("Tech", "Creative", "Home", "Learning", "Health", "Money", "Other")
fun pPct(p: Project) = if (p.tasks.isNotEmpty()) (p.tasks.count { it.x != 0 } * 100.0 / p.tasks.size).roundToInt() else if (p.st == "done") 100 else 0
fun pOver(p: Project) = if (p.st == "done") emptyList() else p.tasks.filter { it.x == 0 && it.due.isNotEmpty() && it.due < todayKey() }
fun pHours(p: Project, from: String? = null) = p.time.filter { from == null || it.d >= from }.sumOf { it.h }
/** tone: "", "ok", "m" (warn), "h" (bad) or "b" (brand). */
data class Badge(val text: String, val tone: String)
fun phealth(p: Project): Badge? {
    val today = todayKey()
    if (p.st == "done") return Badge("Done", "ok")
    if (p.st != "active") return null
    if (p.due.isNotEmpty() && p.due < today) return Badge("Overdue", "h")
    if (pOver(p).isNotEmpty()) return Badge("Late tasks", "m")
    if (p.due.isEmpty()) return null
    val pc = pPct(p)
    val left = dnum(p.due)
    val span = if (p.start.isNotEmpty() && p.start < p.due) maxOf(1, daysBetween(p.start, p.due)) else 0
    val exp = if (span != 0) ((span - left) * 100.0 / span).coerceIn(0.0, 100.0) else null
    return if (if (exp != null) pc + 15 < exp else left <= 7 && pc < 60) Badge("At risk", "m") else Badge("On track", "ok")
}

/* ---------- learning ---------- */
fun State.lstreak(): Int {
    val set = learn.flatMap { l -> l.log.map { it.d } }.toSet()
    var i = if (todayKey() in set) 0 else 1
    var c = 0
    while (ago(i) in set) { c++; i++ }
    return c
}
fun State.lmin(k: String) = learn.sumOf { l -> l.log.filter { it.d == k }.sumOf { it.m } }
fun learnNeed(l: Learn) = if (l.due.isNotEmpty() && l.st == "active" && dnum(l.due) > 0 && l.done < l.total)
    num((l.total - l.done) / dnum(l.due)) + " " + l.unit + " per day to finish on time" else ""

/* ---------- money, bills, health ---------- */
fun State.spentOn(k: String) = spend.filter { it.k != "i" && it.d == k }.sumOf { it.a }
fun inMonth(e: Spend, kind: String) = e.d.take(7) == monthKey() && (e.k == "i") == (kind == "i")
fun State.monthSum(kind: String) = spend.filter { inMonth(it, kind) }.sumOf { it.a }
fun State.catSpent(c: String) = spend.filter { inMonth(it, "x") && it.c == c }.sumOf { it.a }
data class BudgetRow(val c: String, val limit: Double, val spent: Double, val pct: Double)
fun State.budgetRows() = Cats.map { c -> val limit = catBudgets[c] ?: 0.0; val spent = catSpent(c); BudgetRow(c, limit, spent, if (limit > 0) spent / limit * 100 else 0.0) }
fun State.water(k: String) = health.water[k] ?: 0
fun billDue(b: Bill): String {
    val m = monthKey()
    return m + "-" + pad(b.day.coerceIn(1, monthLength(m.take(4).toInt(), m.drop(5).toInt())))
}
data class BillState(val text: String, val tone: String, val rank: Int)
fun billState(b: Bill): BillState {
    val d = billDue(b)
    val today = todayKey()
    if (b.paid == monthKey()) return BillState("Paid", "ok", 9)
    val prev = fromKey(monthKey() + "-01").plusDays(-1).key().take(7)
    val from = b.from
    if (from != null && from <= prev && b.paid < prev) return BillState("Overdue", "h", 0) // last month's bill was never paid
    if (d < today) return BillState("Overdue", "h", 0)
    if (d == today) return BillState("Due today", "m", 1)
    return BillState("In ${dnum(d)}d", "", 2)
}
/** Paying a bill records the expense in Money; un-paying removes it again. */
fun State.toggleBill(b: Bill) {
    val m = monthKey()
    if (b.paid == m) { b.paid = ""; spend.removeAll { it.bid == b.id && it.d.take(7) == m } }
    else { b.paid = m; spend.add(0, Spend(id = newId(), k = "x", a = b.a, l = b.n, c = "Bills", d = todayKey(), bid = b.id)) }
}
/** A habit with "water" in its name is ticked automatically once today's water reaches the target.
 * Never unticked: the tick may be the user's own ("Water the plants"). */
fun State.syncWaterHabit() {
    val h = habits.find { it.n.contains("water", ignoreCase = true) } ?: return
    val t = todayKey()
    if (water(t) >= waterTarget) h.done[t] = 1
}

/* ---------- life score and charts ---------- */
fun State.score(): Int {
    val t = todayKey()
    val p = mutableListOf<Double>()
    val due = allTasks().count { it.x == 0 && it.due.isNotEmpty() && it.due <= t }
    val td = allTasks().count { it.x != 0 && it.f == t }
    if (habits.isNotEmpty()) p.add(habits.count { it.done.containsKey(t) }.toDouble() / habits.size)
    p.add(minOf(1.0, water(t).toDouble() / maxOf(1, waterTarget)))
    if (due + td > 0) p.add(td.toDouble() / (due + td))
    return (p.sum() / p.size * 100).roundToInt()
}
data class Pt(val k: String, val l: String, val v: Double, val hi: Boolean)
fun lastDays(n: Int, f: (String) -> Double): List<Pt> = (n - 1 downTo 0).map { i ->
    val k = ago(i)
    val d = fromKey(k)
    Pt(k, if (n > 8) d.day.toString() else d.said("EEE", d.weekdayName).take(2), f(k), i == 0)
}

/* ---------- calendar and agenda ---------- */
fun State.marks(k: String) = eventsOn(k).isNotEmpty() || datesOn(k).isNotEmpty() ||
    watch.any { it.plan == k && it.st != "done" } || notes.any { it.rem == k && it.st == "on" } || learn.any { it.due == k && it.st == "active" } ||
    proj.any { x -> x.st != "done" && (x.due == k || x.tasks.any { it.x == 0 && it.due == k } || x.ms.any { it.x == 0 && it.due == k }) } ||
    allTasks().any { it.x == 0 && it.due == k }
fun watchSub(w: Watch, mini: Boolean = false): String = listOf(
    w.plat,
    if (w.type == "Series" && (w.se != null || w.ep != null)) "S${w.se ?: 1} E${w.ep ?: 0}" else "",
    if (w.st == "done" && w.rate > 0) "Rated ${w.rate}/5" else "",
    if (w.plan.isNotEmpty() && w.st != "done") "Planned " + dayLabel(w.plan) else "",
).filter { it.isNotEmpty() }.joinToString(" · ").ifEmpty { if (mini) "" else "No details" }

/* ---------- search ---------- */
data class Hit(val k: String, val title: String, val sub: String)
fun State.searchResults(q0: String): List<Hit>? {
    val q = q0.trim().lowercase()
    if (q.length < 2) return null
    val r = mutableListOf<Hit>()
    fun add(k: String, t: String, sub: String) { if (t.lowercase().contains(q)) r.add(Hit(k, t, sub)) }
    personal.forEach { add("personal", it.t, "Personal task") }; office.forEach { add("office", it.t, "Office task") }
    habits.forEach { add("habits", it.n, "Habit") }; dates.forEach { add("dates", it.n, "Yearly date · " + it.kind) }
    alarms.forEach { add("alarms", it.label, "Alarm · " + it.t) }; learn.forEach { add("learn", it.t, "Learning · " + it.kind) }
    proj.forEach { add("proj", it.t + " " + it.desc, "Project · " + it.st) }; notes.forEach { if (it.st == "on") add("notes", it.t + " " + it.body, "Note · " + it.lab) }
    watch.forEach { add("watch", it.t, "Watchlist · " + if (it.type == "Series") "series" else "movie") }; goals.forEach { add("goals", it.t, "Goal") }
    events.forEach { add("calendar", it.t, "Event · " + dayLabel(it.d)) }
    spend.forEach { add("spend", it.l, "Money · " + money(this, it.a)) }; journal.forEach { add("journal", it.txt, "Journal · " + dayLabel(it.d)) }
    subs.forEach { add("subs", it.n, "Subscription") }; bills.forEach { add("bills", it.n, "Bill") }; shop.forEach { add("shop", it.t, "Shopping") }
    docs.forEach { add("docs", it.n, "Document · " + it.kind) }; trips.forEach { add("trips", it.n, "Trip · " + dayLabel(it.from)) }; meds.forEach { add("meds", it.n, "Medicine") }
    return r.take(30)
}

/** One-line status per widget, shown on the Widgets tab. */
fun State.liveStat(k: String): String {
    val t = todayKey()
    return when (k) {
        "habits" -> "${habits.count { it.done.containsKey(t) }}/${habits.size} today"
        "personal" -> "${personal.count { it.x == 0 }} open"
        "office" -> "${office.count { it.x == 0 }} open"
        "calendar" -> "${eventsOn(t).count { !ended(it) }} today"
        "dates" -> "${dates.count { daysTo(it) <= 30 }} in 30 days"
        "alarms" -> "${alarms.count { it.on != 0 }} on"
        "watch" -> "${watch.count { it.st == "todo" }} to watch"
        "notes" -> "${notes.count { it.st == "on" }} notes"
        "learn" -> "${learn.count { it.st == "active" }} active"
        "proj" -> "${proj.count { it.st == "active" }} in progress"
        "spend" -> money(this, spentOn(t)) + " today"
        "goals" -> "${goals.size} goals"
        "health" -> "${water(t)}/$waterTarget glasses"
        "journal" -> if (journal.any { it.d == t }) "Logged today" else "Not logged"
        "subs" -> "${subs.count { it.act != 0 }} active"
        "docs" -> "${docs.count { dnum(it.exp) <= it.lead }} need attention"
        "trips" -> "${trips.count { it.to >= t }} coming up"
        "meds" -> "${meds.count { it.act != 0 }} active"
        "bills" -> "${bills.count { it.paid != monthKey() }} unpaid"
        "shop" -> "${shop.count { it.x == 0 }} to get"
        else -> ""
    }
}

/** Items for the "Things to look at" list on Insights. */
fun State.attention(): List<String> {
    val out = mutableListOf<String>()
    val ov = allTasks().count { isLate(it) }
    if (ov > 0) out.add("$ov overdue task${if (ov > 1) "s" else ""} need attention.")
    dates.filter { daysTo(it) <= 7 }.sortedBy { daysTo(it) }.forEach { out.add("${it.n}: ${inTxt(daysTo(it)).lowercase()}.") }
    budgetRows().filter { it.limit > 0 && it.spent > it.limit }.forEach { out.add("${it.c} is over its budget by ${money(this, it.spent - it.limit)}.") }
    val bu = bills.count { billState(it).rank == 0 }
    if (bu > 0) out.add("$bu bill${if (bu > 1) "s are" else " is"} overdue.")
    habits.map { it to streaks(it.done) }.maxByOrNull { it.second.cur }?.takeIf { it.second.cur > 0 }?.let { out.add("Best streak right now: ${it.first.n} (${it.second.cur} day${if (it.second.cur > 1) "s" else ""}).") }
    goals.filter { it.cur < it.target }.forEach { g ->
        if (g.due.isNotEmpty() && dnum(g.due) < 30 && g.cur / g.target < 0.6) out.add("\"${g.t}\" is ${(g.cur / g.target * 100).roundToInt()}% done with under 30 days left.")
    }
    return out
}

/* ---------- subscriptions ---------- */
val CycleName = mapOf("w" to "week", "m" to "month", "y" to "year")
/** Cost spread over a month, so weekly, monthly and yearly plans can be added together. */
fun perMonth(x: Sub) = when (x.cycle) { "y" -> x.a / 12; "w" -> x.a * 52 / 12; else -> x.a }
fun perYear(x: Sub) = perMonth(x) * 12
/** A renewal date that has passed moves to the next one. */
fun State.rollSubs() {
    val today = todayKey()
    subs.forEach { x ->
        if (x.act == 0 || x.next >= today) return@forEach
        val dom = anchor(x.next, x.dom)
        if (x.cycle != "w") x.dom = dom
        var i = 0
        while (x.next < today && i++ < 800) x.next = addRep(x.next, x.cycle, dom)
    }
}
