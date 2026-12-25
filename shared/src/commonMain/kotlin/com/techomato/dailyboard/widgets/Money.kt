// Money, goals, learning and yearly dates.
package com.techomato.dailyboard.widgets

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.techomato.dailyboard.data.*
import com.techomato.dailyboard.theme.LocalColors
import com.techomato.dailyboard.theme.Size
import com.techomato.dailyboard.ui.*
import kotlin.math.roundToInt

private val Numbers = KeyboardOptions(keyboardType = KeyboardType.Decimal)
private fun amount(v: String): Double? = if (v.isBlank()) 0.0 else v.toDoubleOrNull()?.takeIf { it >= 0 && it <= MaxAmount }
/** Says why a typed amount was not saved. */
@Composable
private fun TooLarge(v: String) { if ((v.toDoubleOrNull() ?: 0.0) > MaxAmount) Note("That number is too large, so it is not saved.", LocalColors.current.bad) }
private fun pctOf(done: Double, total: Double) = if (total > 0) minOf(100.0, done / total * 100) else 100.0

/* ---------------- Money ---------------- */
@Composable
fun SpendCard() {
    val s = board
    val spent = s.monthSum("x")
    val over = s.budgetRows().filter { it.limit > 0 && it.pct >= 100 }
    Card("Money", if (s.budget > 0) money(s, s.budget) + " budget" else "No budget set") {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            BigNum("Today", money(s, s.spentOn(todayKey())))
            BigNum("This month", money(s, spent))
        }
        Box(Modifier.padding(top = 12.dp)) { Bar(if (s.budget > 0) pctOf(spent, s.budget) else 0.0) }
        if (over.isNotEmpty()) T(over.joinToString(", ") { it.c } + " over limit", Modifier.padding(top = 8.dp), size = Size.md, color = LocalColors.current.bad)
    }
}

@Composable
fun SpendPage() {
    val s = board
    val store = store
    val ui = ui
    val c = LocalColors.current
    var cat by remember { mutableStateOf("All") }
    fun typed(n: Double) = if (n > 0) num(n).replace(",", "") else ""
    var budget by remember { mutableStateOf(typed(s.budget)) }
    LaunchedEffect(s.budget) { if (amount(budget) != s.budget) budget = typed(s.budget) } // changed on another device
    val spent = s.monthSum("x")
    val income = s.monthSum("i")
    val pct = if (s.budget > 0) pctOf(spent, s.budget) else 0.0
    val list = s.spend.filter { cat == "All" || it.c == cat || (cat == "Income" && it.k == "i") }.sortedWith(compareByDescending<Spend> { it.d }.thenByDescending { it.id })

    Stats(listOf(money(s, s.spentOn(todayKey())) to "Spent today", money(s, spent) to "Spent this month", money(s, income - spent) to "Net this month"))
    Card("Budget", "${pct.roundToInt()}% used") {
        Bar(pct)
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            T(
                if (s.budget <= 0) "Set a monthly budget" else if (spent > s.budget) "Over by " + money(s, spent - s.budget) else money(s, s.budget - spent) + " left",
                Modifier.weight(1f), size = Size.md, color = if (s.budget > 0 && spent > s.budget) c.bad else c.muted,
            )
            Input(budget, { v -> budget = v; amount(v)?.let { store.update { this.budget = it } } }, "", "Monthly budget", Modifier.width(110.dp), keyboard = Numbers)
        }
        TooLarge(budget)
    }
    Card("Last 14 days", "expenses") { Bars(lastDays(14) { s.spentOn(it) }, { money(s, it) }) }
    Card("By category", "this month · set a limit for any") {
        s.budgetRows().forEach { r -> // fixed order, so a row does not jump while its limit is typed
            key(r.c) {
                var limit by remember { mutableStateOf(typed(r.limit)) }
                LaunchedEffect(r.limit) { if (amount(limit) != r.limit) limit = typed(r.limit) }
                Column(Modifier.padding(vertical = 8.dp), Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            T(r.c, weight = FontWeight.Medium)
                            T(
                                if (r.limit <= 0) "${money(s, r.spent)} spent, no limit" else if (r.pct >= 100) "${money(s, r.spent - r.limit)} over"
                                else "${money(s, r.spent)} of ${money(s, r.limit)} · ${money(s, r.limit - r.spent)} left",
                                size = Size.xs, color = if (r.pct >= 100) c.bad else c.muted,
                            )
                        }
                        Input(limit, { v ->
                            limit = v
                            val n = amount(v)
                            store.update { if (v.isBlank()) catBudgets.remove(r.c) else if (n != null) catBudgets[r.c] = n }
                        }, "No limit", "${r.c} monthly limit", Modifier.width(112.dp), keyboard = Numbers)
                    }
                    TooLarge(limit)
                    if (r.limit > 0 || r.spent > 0) Bar(if (r.limit > 0) r.pct else if (spent > 0) r.spent / spent * 100 else 0.0, if (r.pct >= 100) "bad" else if (r.pct >= 80) "warn" else "")
                }
            }
        }
        Note("Without a limit the bar shows that category's share of this month's spending.")
    }
    Card("History", "tap to edit") {
        Chips { (listOf("All") + Cats + "Income").forEach { k -> Chip(k, { cat = k }, cat == k) } }
        if (list.isEmpty()) Empty("No entries.")
        list.forEachIndexed { i, e ->
            if (i == 0 || list[i - 1].d != e.d) Day(dayLabel(e.d), money(s, s.spentOn(e.d)))
            key(e.id) {
                ListRow(e.l.ifEmpty { "Entry" }, e.c + if (e.bid != null) " · paid from Bills" else "", { ui.openSheet("spend", id = e.id) }) {
                    T((if (e.k == "i") "+" else "") + money(s, e.a), weight = FontWeight.SemiBold, color = if (e.k == "i") c.ok else c.ink)
                }
            }
        }
    }
}

/* ---------------- Goals ---------------- */
@Composable
fun GoalsCard() {
    val s = board
    Card("Goals", "${s.goals.size} active") {
        if (s.goals.isEmpty()) Empty("No goals yet.")
        s.goals.take(3).forEach { key(it.id) { ProgressRow(it.t, pctOf(it.cur, it.target)) } }
    }
}

/** A title, a line under it and an Edit link: the head of a goal or learning card. */
@Composable
private fun EditHead(onEdit: () -> Unit, content: @Composable ColumnScope.() -> Unit) = Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
    Column(Modifier.weight(1f), content = content)
    LinkBtn("Edit", onEdit)
}

@Composable
private fun Recent(title: String, rows: List<Pair<String, String>>) {
    T(title, Modifier.padding(top = 12.dp), weight = FontWeight.SemiBold)
    rows.forEach { (day, value) -> ListRow(day) { T(value, weight = FontWeight.SemiBold) } }
}

@Composable
fun GoalsPage() {
    val s = board
    val ui = ui
    val c = LocalColors.current
    val g = s.goals
    val avg = if (g.isEmpty()) 0 else (g.sumOf { pctOf(it.cur, it.target) } / g.size).roundToInt()
    Stats(listOf("${g.size}" to "Goals", "${g.count { it.cur >= it.target }}" to "Reached", "$avg%" to "Avg progress"))
    if (g.isEmpty()) Card { Empty("No goals yet. Tap Add.") }
    g.forEach { x ->
        val p = pctOf(x.cur, x.target)
        val left = if (x.due.isNotEmpty()) dnum(x.due) else null
        val need = if (left != null && left > 0 && x.cur < x.target) "${num((x.target - x.cur) / left)} ${x.unit} per day to finish on time" else ""
        key(x.id) {
            Card {
                EditHead({ ui.openSheet("goal", id = x.id) }) {
                    T(x.t, weight = FontWeight.SemiBold)
                    T("${num(x.cur)} of ${num(x.target)} ${x.unit}" + if (left != null) " · " + if (left < 0) "past target date" else "$left days left" else "", size = Size.xs, color = c.muted)
                }
                Box(Modifier.padding(vertical = 12.dp)) { Bar(p) }
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    T("${p.roundToInt()}%" + if (need.isNotEmpty()) " · $need" else "", Modifier.weight(1f), size = Size.md, color = c.muted)
                    Btn("Log progress", { ui.openSheet("glog", x.id.toString()) })
                }
                if (x.log.isNotEmpty()) Recent("Recent progress", x.log.sortedByDescending { it.d }.take(3).map { dayLabel(it.d) to "+${num(it.v)} ${x.unit}" })
            }
        }
    }
}

/* ---------------- Learning ---------------- */
@Composable
fun LearnCard() {
    val s = board
    val active = s.learn.filter { it.st == "active" }
    val week = lastDays(7) { s.lmin(it).toDouble() }.sumOf { it.v }.toInt()
    val streak = s.lstreak()
    Card("Learning", "${active.size} active") {
        if (active.isEmpty()) Empty("Nothing in progress.")
        active.take(3).forEach { key(it.id) { ProgressRow(it.t, pctOf(it.done, it.total)) } }
        Note("$week min this week" + if (streak > 0) " · $streak-day study streak" else "")
    }
}

@Composable
fun LearnPage() {
    val s = board
    val ui = ui
    val c = LocalColors.current
    var tab by remember { mutableStateOf("active") }
    fun by(f: String) = s.learn.filter { if (f == "done") it.st == "done" else it.st != "done" }
    val list = if (tab == "done") by(tab).sortedByDescending { it.f.orEmpty() } else by(tab).sortedBy { it.due.ifEmpty { "9999" } }
    Stats(listOf("${s.learn.count { it.st == "active" }}" to "In progress", "${lastDays(7) { s.lmin(it).toDouble() }.sumOf { it.v }.toInt()}" to "Minutes this week", "${s.lstreak()}" to "Day streak"))
    Card("Study time", "minutes, last 14 days") { Bars(lastDays(14) { s.lmin(it).toDouble() }, { "${it.roundToInt()} min" }) }
    Seg(tab, listOf("active" to "In progress ${by("active").size}", "done" to "Finished ${by("done").size}"), { tab = it })
    if (list.isEmpty()) Card { Empty(if (tab == "done") "Nothing finished yet." else "Nothing in progress. Tap Add.") }
    list.forEach { l ->
        val p = pctOf(l.done, l.total)
        val left = if (l.due.isNotEmpty() && l.st != "done") dleft(l.due) else ""
        val need = learnNeed(l)
        val mins = l.log.sumOf { it.m }
        key(l.id) {
            Card {
                EditHead({ ui.openSheet("learn", id = l.id) }) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        T(l.t, Modifier.weight(1f, fill = false), weight = FontWeight.SemiBold)
                        Tag(l.kind)
                        if (l.st == "paused") Tag("Paused", "m")
                    }
                    T(
                        (if (l.src.isNotEmpty()) "${l.src} · " else "") + "${num(l.done)} of ${num(l.total)} ${l.unit}" + (if (left.isNotEmpty()) " · $left" else "") +
                            if (l.st == "done" && !l.f.isNullOrEmpty()) " · finished ${dayLabel(l.f!!)}" else "",
                        size = Size.xs, color = c.muted,
                    )
                }
                Box(Modifier.padding(vertical = 12.dp)) { Bar(p) }
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    T("${p.roundToInt()}%" + (if (need.isNotEmpty()) " · $need" else "") + if (mins > 0) " · ${mins / 60}h ${mins % 60}m studied" else "", Modifier.weight(1f), size = Size.md, color = c.muted)
                    if (l.st != "done") Btn("Log session", { ui.openSheet("llog", l.id.toString()) })
                }
                if (l.note.isNotEmpty()) Note(l.note)
                if (l.log.isNotEmpty()) Recent("Recent sessions", l.log.sortedByDescending { it.d }.take(3).map { dayLabel(it.d) + (if (it.m > 0) " · ${it.m} min" else "") to "+${num(it.v)} ${l.unit}" })
            }
        }
    }
}

/* ---------------- Yearly dates ---------------- */
@Composable
fun DateRow(x: YDate) {
    val ui = ui
    val n = daysTo(x)
    val next = nextOcc(x)
    val d = fromKey(next)
    ListRow(x.n, "${d.said("dMMM", "${d.day} ${d.monthName.take(3)}")} · ${if (x.kind == "Other") "" else x.kind + " · "}${dateLabel(x, next.take(4).toInt())}", { ui.openSheet("date", id = x.id) }) {
        Tag(inTxt(n), if (n == 0) "ok" else if (n <= x.rem) "m" else "")
    }
}

@Composable
fun DatesCard() {
    val s = board
    val list = s.dates.sortedBy { daysTo(it) }
    Card("Yearly dates", "${s.dates.count { daysTo(it) <= 30 }} in 30 days") {
        if (list.isEmpty()) Empty("No dates yet.")
        list.take(3).forEach { key(it.id) { DateRow(it) } }
        if (list.size > 3) MoreLink("dates", list.size - 3)
    }
}

private fun monthOf(x: YDate): String { val next = nextOcc(x); return fromKey(next).let { it.said("MMMM", it.monthName) } + if (next.take(4) != todayKey().take(4)) " " + next.take(4) else "" }

@Composable
fun DatesPage() {
    val s = board
    var kind by remember { mutableStateOf("All") }
    val all = s.dates.sortedBy { daysTo(it) }
    val list = all.filter { kind == "All" || it.kind == kind }
    val first = all.firstOrNull()?.let { val n = daysTo(it); if (n == 0) "Today" else "$n ${if (n == 1) "day" else "days"}" } ?: "–"
    Stats(listOf(first to "Until next", "${all.count { daysTo(it) <= 30 }}" to "In next 30 days", "${all.size}" to "Saved dates"))
    if (all.isNotEmpty()) Note("Next: ${all[0].n}")
    Chips { listOf("All" to "All", "Birthday" to "Birthdays", "Anniversary" to "Anniversaries", "Other" to "Other").forEach { (k, l) -> Chip(l, { kind = k }, kind == k) } }
    Card("Coming up", "tap to edit") {
        if (list.isEmpty()) Empty("No dates here. Tap Add.")
        list.forEachIndexed { i, x ->
            if (i == 0 || monthOf(list[i - 1]) != monthOf(x)) Day(monthOf(x))
            key(x.id) { DateRow(x) }
        }
    }
    Note("These repeat every year. Each one sends a notification at 9:00 on the day you chose (allow notifications in Alarms).")
}
