package com.techomato.dailyboard.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.techomato.dailyboard.data.*
import com.techomato.dailyboard.theme.LocalColors
import com.techomato.dailyboard.theme.Size
import com.techomato.dailyboard.ui.*
import com.techomato.dailyboard.widgets.board
import kotlin.math.abs
import kotlin.math.roundToInt

private val Days = listOf("M", "T", "W", "T", "F", "S", "S")
private val DayName = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")
private fun weekday(k: String) = fromKey(k).dayOfWeek.ordinal // Monday is 0

@Composable
private fun Caption(a: String, b: String) = Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), Arrangement.SpaceBetween) {
    T(a, size = Size.xs, color = LocalColors.current.muted)
    T(b, size = Size.xs, color = LocalColors.current.muted)
}

@Composable
private fun RowScope.Tile(value: String, label: String) {
    val c = LocalColors.current
    Column(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(c.panel2).padding(12.dp)) {
        T(value, size = Size.xl, weight = FontWeight.Bold, color = c.panelStrong)
        T(label, size = Size.xs, color = c.panelText)
    }
}

@Composable
fun InsightsPage() = Screen {
    val s = board
    val c = LocalColors.current
    var span by remember { mutableStateOf("7") }
    val n = span.toInt()
    val rv = remember(s, n) { s.review(n) }
    val days = lastDays(n) { 0.0 }
    val keys = days.map { it.k }
    val prev = lastDays(2 * n) { 0.0 }.take(n).map { it.k }
    val set = keys.toSet()
    val habits = s.habits.size
    fun pts(f: (String) -> Double) = days.mapIndexed { i, d -> Pt(d.k, d.l, f(d.k), i == n - 1) }

    // habits: share of habits done each day, and which weekday is strongest over the last 8 weeks
    fun pct(k: String) = if (habits == 0) 0.0 else (s.habits.count { it.done.containsKey(k) } * 100.0 / habits).roundToInt().toDouble()
    val rate = if (habits == 0) 0 else (keys.sumOf { pct(it) } / n).roundToInt()
    val weeks = lastDays(56) { 0.0 }.map { it.k }
    val byDay = Days.indices.map { d ->
        val ks = weeks.filter { weekday(it) == d }
        if (ks.isEmpty()) 0 else (ks.sumOf { pct(it) } / ks.size).roundToInt()
    }
    val best = byDay.max()
    val bestDay = byDay.indexOf(best)

    // money
    val total = keys.sumOf { s.spentOn(it) }
    val before = prev.sumOf { s.spentOn(it) }
    val cats = s.spend.filter { it.k != "i" && it.d in set }.groupBy { it.c }.map { (name, rows) -> name to rows.sumOf { it.a } }.sortedByDescending { it.second }
    val monthSpent = s.monthSum("x")

    // health and mood
    val hit = keys.count { s.water(it) >= s.waterTarget }
    val sleep = keys.map { s.health.sleep[it]?.takeIf { h -> h > 0 } }
    val slept = sleep.filterNotNull()
    val mood = keys.map { k -> s.journal.filter { it.d == k && it.mood > 0 }.map { it.mood.toDouble() }.takeIf { it.isNotEmpty() }?.average() }
    val moods = mood.filterNotNull()
    val kg = s.weight.sortedBy { it.d }.takeLast(30).map { it.v }
    val done = s.allTasks().filter { it.x != 0 && it.f in set }
    val notes = s.attention()

    TopBar()
    Seg(span, listOf("7" to "Last 7 days", "30" to "Last 30 days"), { span = it })
    Column(Modifier.fillMaxWidth().box(c.panel, c.panelLine, 16.dp).padding(16.dp), Arrangement.spacedBy(12.dp)) {
        Column {
            T("Last $n days", size = Size.xs, color = c.panelText)
            T(if (habits > 0) "$rate% of habits done" else "Your summary", size = Size.xxl, weight = FontWeight.Bold, color = c.panelStrong)
        }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            Tile("${done.size}", "Tasks done")
            Tile("$hit/$n", "Water goal")
            Tile(if (moods.isEmpty()) "–" else num(moods.average()), "Avg mood")
        }
    }

    Card("Focus next") {
        if (rv.focus.isEmpty()) Empty("Nothing stands out. Keep going.")
        rv.focus.forEach { ListRow(it) }
    }

    Card("Habits", "share of habits done each day") {
        if (habits == 0) Empty("Add a habit to see how it goes.")
        else Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Columns(pts(::pct), "Habits done per day, percent", { "${num(it)}%" }, top = 100.0)
            Column {
                Caption("By weekday, last 8 weeks", if (best > 0) "Strongest: ${DayName[bestDay]}" else "")
                Columns(byDay.mapIndexed { i, v -> Pt("$i", Days[i], v.toDouble(), i == bestDay && best > 0) }, "Habits done by weekday, percent", { "${num(it)}%" }, top = 100.0, height = 72.dp)
            }
            Column {
                Caption("Ranking", "30-day rate")
                s.habits.map { it to streaks(it.done).rate }.sortedByDescending { it.second }.forEach { (h, r) ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                        T(h.n, Modifier.weight(1f), size = Size.md, lines = 1)
                        Box(Modifier.weight(2f)) { Bar(r.toDouble()) }
                        T("$r%", Modifier.width(40.dp), size = Size.md, align = TextAlign.End)
                    }
                }
            }
        }
    }

    Card("Money", "last $n days") {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                BigNum("spent", money(s, total))
                BigNum("previous $n days", money(s, before))
            }
            if (before > 0) T(
                "${if (total <= before) "Down " else "Up "}${abs(((total - before) / before * 100).roundToInt())}% on the previous $n days.",
                size = Size.md, color = if (total <= before) c.ok else c.bad,
            )
            if (total > 0) {
                Columns(pts { s.spentOn(it) }, "Spending per day", { money(s, it) })
                Donut(cats.map { (name, v) -> Part(name, v, money(s, v)) }, "Spending by category")
            } else Empty("No spending in this period.")
            if (s.budget > 0) Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Bar(monthSpent / s.budget * 100, if (monthSpent > s.budget) "bad" else if (monthSpent > s.budget * 0.8) "warn" else "")
                T("${money(s, monthSpent)} of your ${money(s, s.budget)} monthly budget", size = Size.xs, color = c.muted)
            }
        }
    }

    Card("Health", "last $n days") {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Column {
                Caption("Water, glasses a day", "goal ${s.waterTarget}")
                Columns(pts { s.water(it).toDouble() }, "Water per day", target = s.waterTarget.toDouble())
            }
            if (slept.size > 1) Column {
                Caption("Sleep, hours", "${num(slept.min())} to ${num(slept.max())} h, average ${num(slept.average())} h")
                Trend(sleep, "Sleep per night", fmt = { "${num(it)} h" })
            } else Empty("Log sleep on two nights to see a trend.")
            if (kg.size > 1) Column {
                Caption("Weight, kg", "now ${num(kg.last())}, ${if (kg.last() <= kg.first()) "down" else "up"} ${num(abs(kg.last() - kg.first()))} since first entry shown")
                Trend(kg, "Weight", fmt = { "${num(it)} kg" })
            }
        }
    }

    Card("Mood", "from your journal") {
        if (moods.size > 1) {
            Caption("1 rough, 5 great", "average ${num(moods.average())}")
            Trend(mood, "Mood per day", min = 1.0, max = 5.0)
        } else Empty("Write journal entries on two days to see your mood trend.")
    }

    Card("Tasks finished", "${done.size} in $n days") {
        if (done.isEmpty()) Empty("No finished tasks in this period.")
        else Columns(pts { k -> done.count { it.f == k }.toDouble() }, "Tasks finished per day")
    }

    Card("Review", "last $n days vs the $n before") {
        rv.metrics.forEach { m ->
            Row(Modifier.fillMaxWidth().divider(c.line).heightIn(min = 44.dp).padding(vertical = 10.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    T(m.label, weight = FontWeight.Medium)
                    if (m.delta.isNotEmpty()) T(m.delta, size = Size.xs, color = if (m.good == true) c.ok else if (m.good == false) c.bad else c.muted)
                }
                T(m.value, weight = FontWeight.Bold)
            }
        }
    }

    Card("Things to look at") {
        if (notes.isEmpty()) Empty("Nothing needs attention.")
        notes.forEach { ListRow(it) }
    }
}
