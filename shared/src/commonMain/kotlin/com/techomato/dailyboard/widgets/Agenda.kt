package com.techomato.dailyboard.widgets

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size as GSize
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.techomato.dailyboard.data.*
import com.techomato.dailyboard.theme.LocalColors
import com.techomato.dailyboard.theme.Size
import com.techomato.dailyboard.ui.*

private fun greeting() = now().hour.let { if (it < 12) "Good morning" else if (it < 18) "Good afternoon" else "Good evening" }

@Composable
fun Hero() {
    val s = board
    val c = LocalColors.current
    val t = todayKey()
    val score = s.score()
    val progress by animateFloatAsState(score / 100f, tween(1000))
    val due = s.allTasks().count { it.x == 0 && it.due.isNotEmpty() && it.due <= t }
    val date = today().let { it.said("EEEEdMMMM", "${it.weekdayName}, ${it.day} ${it.monthName}") }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(c.panel).padding(18.dp), Arrangement.spacedBy(16.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                T(date, size = Size.md, color = c.panelText)
                T(greeting() + if (s.name.isNotEmpty()) ", ${s.name}" else "", Modifier.padding(top = 2.dp), size = Size.xl, weight = FontWeight.Bold, color = c.panelStrong, tight = true)
            }
            Box(Modifier.size(84.dp).clearAndSetSemantics { contentDescription = "Life score $score out of 100" }, Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    val w = 8.dp.toPx()
                    val inset = 8.dp.toPx()
                    val box = GSize(size.width - inset * 2, size.height - inset * 2)
                    drawArc(c.panelLine, 0f, 360f, false, Offset(inset, inset), box, style = Stroke(w))
                    drawArc(c.ring, -90f, progress * 360f, false, Offset(inset, inset), box, style = Stroke(w, cap = StrokeCap.Round))
                }
                T("$score", size = Size.xl, weight = FontWeight.Bold, color = c.panelStrong, align = TextAlign.Center)
            }
        }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            listOf("${s.habits.count { t in it.done }}/${s.habits.size}" to "Habits", "$due" to "Tasks due", "${s.water(t)}/${s.waterTarget}" to "Water").forEach { (v, l) ->
                Column(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(c.panel2).padding(horizontal = 12.dp, vertical = 10.dp)) {
                    T(v, size = Size.lg, weight = FontWeight.Bold, color = c.panelStrong, tight = true)
                    T(l, size = Size.xs, color = c.panelText)
                }
            }
        }
    }
}

private class Entry(val key: String, val node: @Composable () -> Unit)

/** Everything that needs attention today, pulled from every widget. */
@Composable
fun Agenda() {
    val now = rememberNow()
    val s = board
    val store = store
    val ui = ui
    val c = LocalColors.current
    var all by remember { mutableStateOf(false) }
    val t = todayKey()
    val rows = mutableListOf<Entry>()
    fun add(key: String, node: @Composable () -> Unit) { rows.add(Entry(key, node)) }
    fun info(key: String, title: String, sub: String, tag: String, tone: String, open: () -> Unit) = add(key) { ListRow(title, sub, open) { Tag(tag, tone) } }

    s.eventsOn(t).filter { it.tid == null && !ended(it, now) }.sortedWith(evOrder).forEach { e -> add("e${e.id}") { EvRow(e) } }
    listOf("personal", "office").flatMap { k -> s.taskList(k).map { k to it } }
        .filter { (_, x) -> x.x == 0 && x.due.isNotEmpty() && x.due <= t }.sortedWith { a, b -> openOrder.compare(a.second, b.second) }
        .forEach { (k, x) ->
            val d = dueTxt(x)
            add("t${x.id}") { CheckRow(false, { store.toggleTask(k, x.id) }, "Mark done: ${x.t}", x.t, d.text, d.late) { PrioTag(x.p) } }
        }
    s.habits.filter { t !in it.done }.forEach { h ->
        add("h${h.id}") { CheckRow(false, { store.toggleHabit(h.id, t) }, "Mark done: ${h.n}", h.n, if (h.rt.isNotEmpty()) "Habit · ${h.rt}" else "Habit") }
    }
    s.doses().filter { !it.on }.forEach { x ->
        add("m${x.med.id}${x.time}") {
            CheckRow(false, { store.takeDose(x.med.id, x.time) }, "Taken: ${x.med.n} at ${x.time}", if (x.med.dose.isNotEmpty()) "${x.med.n} · ${x.med.dose}" else x.med.n, "Medicine · ${x.time}")
        }
    }
    val glasses = s.water(t)
    if (glasses < s.waterTarget) info("water", "Water", "$glasses/${s.waterTarget} glasses so far", "Today", "b") { ui.open("health") }
    s.goals.filter { it.due == t && it.cur < it.target }.forEach { g -> info("g${g.id}", "Goal: ${g.t}", "${num(g.cur)}/${num(g.target)} ${g.unit}", "Due", "b") { ui.open("goals") } }
    s.subs.filter { it.act != 0 && it.next == t }.forEach { x -> info("s${x.id}", "${x.n} renews", money(s, x.a), "Today", "m") { ui.open("subs") } }
    s.docs.filter { it.exp == t }.forEach { d -> info("c${d.id}", "${d.n} expires", d.kind, "Today", "h") { ui.open("docs") } }
    s.trips.filter { it.from == t }.forEach { x -> info("r${x.id}", "Trip starts: ${x.n}", "${x.items.count { it.x != 0 }}/${x.items.size} packed", "Today", "b") { ui.open("trips") } }
    s.learn.filter { it.due == t && it.st == "active" }.forEach { l -> info("l${l.id}", "Finish: ${l.t}", "", "Target", "b") { ui.open("learn") } }
    s.proj.filter { it.st != "done" }.forEach { x ->
        fun row(k: String, l: String, title: String, tag: String) = info("p${x.id}$k", "$l: $title", x.t, tag, if (tag == "Overdue") "h" else "b") { ui.openProject(x.id) }
        if (x.due == t) row("t", "Target", x.t, "Today")
        x.ms.forEach { if (it.x == 0 && it.due == t) row("m${it.id}", "Milestone", it.t, "Today") }
        x.tasks.forEach { k ->
            if (k.x == 0 && k.due == t) row("k${k.id}", "Task", k.t, "Today")
            else if (k.x == 0 && k.due.isNotEmpty() && k.due < t && x.st == "active") row("k${k.id}", "Task", k.t, "Overdue")
        }
    }
    s.notes.filter { it.rem == t && it.st == "on" }.forEach { n -> info("n${n.id}", "Note: ${ntitle(n)}", "", "Reminder", "b") { ui.openNote(n.id) } }
    s.watch.filter { it.plan == t && it.st != "done" }.forEach { w ->
        info("w${w.id}", "Watch: ${w.t}", (if (w.type == "Series") "Web series" else "Movie") + if (w.plat.isNotEmpty()) " · ${w.plat}" else "", "Tonight", "b") { ui.open("watch") }
    }
    s.dates.filter { daysTo(it) <= it.rem }.sortedBy { daysTo(it) }.forEach { x ->
        val n = daysTo(x)
        info("d${x.id}", x.n, "${if (x.kind == "Other") "Yearly date" else x.kind} · ${dateLabel(x, nextOcc(x).take(4).toInt())}", inTxt(n), if (n == 0) "ok" else "m") { ui.open("dates") }
    }
    s.bills.filter { billState(it).rank <= 1 }.forEach { b -> val st = billState(b); info("b${b.id}", "${b.n} bill", money(s, b.a), st.text, st.tone) { ui.open("bills") } }

    Card("Today's agenda", "${rows.size} ${if (rows.size == 1) "item" else "items"}") {
        if (rows.isEmpty()) T("Nothing urgent today.", Modifier.fillMaxWidth().padding(vertical = 16.dp), color = c.muted, align = TextAlign.Center)
        (if (all) rows else rows.take(8)).forEach { key(it.key) { it.node() } }
        if (rows.size > 8) Box(Modifier.padding(top = 4.dp)) { LinkBtn(if (all) "Show less" else "Show all ${rows.size}", { all = !all }, color = c.brandDeep) }
    }
}
