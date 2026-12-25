// Shopping, bills, watchlist, journal and health.
package com.techomato.dailyboard.widgets

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import com.techomato.dailyboard.data.State
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.techomato.dailyboard.data.*
import com.techomato.dailyboard.theme.LocalColors
import com.techomato.dailyboard.theme.Size
import com.techomato.dailyboard.ui.*
import kotlin.random.Random

/* ---------------- Shopping ---------------- */
@Composable
fun ShopCard() {
    val store = store
    val list = board.shop.filter { it.x == 0 }
    Card("Shopping list", "${list.size} to get") {
        if (list.isEmpty()) Empty("List is empty.")
        list.take(4).forEach { t -> key(t.id) { CheckRow(false, { store.update { shop.find { it.id == t.id }?.x = 1 } }, "Got it: ${t.t}", t.t, t.q) } }
        if (list.size > 4) MoreLink("shop", list.size - 4)
    }
}

@Composable
fun ShopPage() {
    val s = board
    val store = store
    val ui = ui
    var text by remember { mutableStateOf("") }
    var sure by remember { mutableStateOf(false) }
    val list = s.shop.sortedBy { it.x }
    val got = s.shop.count { it.x != 0 }
    QuickAdd(text, { text = it }, { val t = text.trim(); if (t.isNotEmpty()) { store.update { shop.add(ShopItem(id = newId(), t = t)) }; text = "" } }, "Add an item")
    Card("List", "${s.shop.size - got} to get") {
        if (list.isEmpty()) Empty("List is empty.")
        list.forEach { t ->
            key(t.id) {
                CheckRow(t.x != 0, { store.update { shop.find { it.id == t.id }?.let { it.x = if (it.x != 0) 0 else 1 } } }, "${if (t.x != 0) "Put back" else "Got it"}: ${t.t}", t.t, t.q, onClick = { ui.openSheet("shop", id = t.id) })
            }
        }
        if (got > 0) Btn(if (sure) "Confirm: remove $got" else "Clear checked items", {
            if (!sure) sure = true else { store.update { shop.removeAll { it.x != 0 } }; sure = false }
        }, Modifier.fillMaxWidth().padding(top = 16.dp), ghost = !sure, danger = sure)
    }
}

/* ---------------- Bills ---------------- */
private fun sortedBills(list: List<Bill>) = list.sortedWith(compareBy<Bill> { billState(it).rank }.thenBy { it.day })

@Composable
fun BillsCard() {
    val s = board
    val list = sortedBills(s.bills).filter { billState(it).rank < 9 }
    Card("Bills", "${list.size} unpaid") {
        if (list.isEmpty()) Empty("All bills paid this month.")
        list.take(3).forEach { x ->
            val st = billState(x)
            key(x.id) { ListRow(x.n, "${money(s, x.a)} · due ${dayLabel(billDue(x))}") { Tag(st.text, st.tone) } }
        }
    }
}

@Composable
fun BillsPage() {
    val s = board
    val store = store
    val ui = ui
    val m = monthKey()
    val unpaid = s.bills.filter { it.paid != m }
    val list = sortedBills(s.bills)
    Stats(listOf(money(s, s.bills.sumOf { it.a }) to "Monthly total", money(s, unpaid.sumOf { it.a }) to "Still to pay", "${unpaid.size}" to "Unpaid"))
    Card("This month") {
        if (list.isEmpty()) Empty("No bills yet.")
        list.forEach { b ->
            val st = billState(b)
            key(b.id) {
                CheckRow(
                    b.paid == m, { store.update { bills.find { it.id == b.id }?.let { toggleBill(it) } } }, "${if (b.paid == m) "Mark unpaid" else "Mark paid"}: ${b.n}", b.n,
                    "${money(s, b.a)} · due ${dayLabel(billDue(b))}", onClick = { ui.openSheet("bill", id = b.id) },
                ) { Tag(st.text, st.tone) }
            }
        }
    }
}

/* ---------------- Watchlist ---------------- */
@Composable
private fun WatchRow(w: Watch, mini: Boolean = false) {
    val store = store
    val ui = ui
    val done = w.st == "done"
    CheckRow(
        done, { store.update { watch.find { it.id == w.id }?.let { it.st = if (it.st == "done") "todo" else "done"; it.f = if (it.st == "done") todayKey() else null } } },
        "${if (done) "Move back to the list" else "Mark watched"}: ${w.t}", w.t,
        watchSub(w, mini) + if (!mini && w.type == "Series" && !done) " · tap +1 below" else "",
        onClick = { ui.openSheet("watch", id = w.id) },
    ) { if (w.st == "doing") Tag("Watching", "ok") else Tag(if (w.type == "Series") "Series" else "Movie", if (w.type == "Series") "b" else "") }
}

private val planned = compareBy<Watch> { it.plan.ifEmpty { "9999" } }.thenByDescending { it.id }

@Composable
fun WatchCard() {
    val list = board.watch.filter { it.st != "done" }.sortedWith(compareBy<Watch> { if (it.st == "doing") 0 else 1 }.then(planned))
    Card("Watchlist", "${list.size} to go") {
        if (list.isEmpty()) Empty("Nothing queued. Add something to watch.")
        list.take(4).forEach { key(it.id) { WatchRow(it, mini = true) } }
        if (list.size > 4) MoreLink("watch", list.size - 4)
    }
}

@Composable
fun WatchPage() {
    val s = board
    val store = store
    val c = LocalColors.current
    var tab by remember { mutableStateOf("todo") }
    var type by remember { mutableStateOf("All") }
    var q by remember { mutableStateOf("") }
    var text by remember { mutableStateOf("") }
    var newType by remember { mutableStateOf("Movie") }
    var pick by remember { mutableStateOf(0L) }
    fun by(st: String) = s.watch.filter { it.st == st }
    fun typed(w: Watch) = type == "All" || w.type == type
    val picked = s.watch.find { it.id == pick }
    fun choose() { val from = s.watch.filter { it.st == "todo" && typed(it) && it.id != pick }; if (from.isNotEmpty()) pick = from[Random.nextInt(from.size)].id }
    val found = by(tab).filter { typed(it) && "${it.t} ${it.plat} ${it.note}".lowercase().contains(q.lowercase()) }
    val list = if (tab == "done") found.sortedByDescending { it.f.orEmpty() } else found.sortedWith(planned)
    val rated = if (tab == "done") found.filter { it.rate > 0 } else emptyList()

    Stats(listOf("${by("todo").size}" to "To watch", "${by("doing").size}" to "Watching", "${by("done").size}" to "Watched"))
    if (picked != null && picked.st == "todo") Card("Tonight's pick") {
        T(picked.t, size = Size.xl, weight = FontWeight.Bold)
        T((if (picked.type == "Series") "Web series" else "Movie") + if (picked.plat.isNotEmpty()) " · ${picked.plat}" else "", Modifier.padding(bottom = 12.dp), color = c.muted)
        Chips {
            Btn("Start watching", { store.update { watch.find { it.id == picked.id }?.st = "doing" }; pick = 0; tab = "doing" })
            Btn("Pick another", ::choose, ghost = true)
            LinkBtn("Dismiss", { pick = 0 })
        }
    }
    QuickAdd(text, { text = it }, {
        val t = text.trim()
        if (t.isNotEmpty()) { store.update { watch.add(0, Watch(id = newId(), t = t, type = newType, c = todayKey())) }; text = "" }
    }, "Add a movie or series") { Chip(newType, { newType = if (newType == "Movie") "Series" else "Movie" }, on = true) }
    Seg(tab, listOf("todo" to "To watch ${by("todo").size}", "doing" to "Watching ${by("doing").size}", "done" to "Watched ${by("done").size}"), { tab = it })
    Chips {
        listOf("All" to "All", "Movie" to "Movies", "Series" to "Web series").forEach { (k, l) -> Chip(l, { type = k; pick = 0 }, type == k) }
        if (tab == "todo") Chip("Pick for me", ::choose)
    }
    Input(q, { q = it }, "Search title, platform or note", "Search watchlist")
    Card {
        if (list.isEmpty()) Empty("Nothing here.")
        list.forEachIndexed { i, w ->
            if (tab == "done" && (i == 0 || list[i - 1].f != w.f)) Day(w.f?.let(::dayLabel) ?: "Earlier")
            key(w.id) {
                WatchRow(w)
                if (w.type == "Series" && w.st != "done") Box(Modifier.padding(start = 34.dp, bottom = 4.dp)) {
                    LinkBtn("+1 episode", { store.update { watch.find { it.id == w.id }?.let { it.ep = (it.ep ?: 0) + 1; if ((it.se ?: 0) == 0) it.se = 1; if (it.st == "todo") it.st = "doing" } } }, color = c.brandDeep)
                }
                if (tab != "done" && w.note.isNotEmpty()) Box(Modifier.padding(start = 34.dp, bottom = 6.dp)) { Note(w.note) }
            }
        }
        if (rated.isNotEmpty()) Note("Average rating: ${num(rated.sumOf { it.rate }.toDouble() / rated.size)} of 5")
    }
}

/* ---------------- Journal ---------------- */
@Composable
fun JournalCard() {
    val s = board
    val store = store
    val c = LocalColors.current
    val t = todayKey()
    val entry = s.journal.find { it.d == t }
    val last = s.journal.maxByOrNull { it.d }
    Card("Journal", if (entry != null) "Logged today" else "Not logged") {
        T("How are you today?", Modifier.padding(bottom = 8.dp), size = Size.md, color = c.muted)
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
            for (m in 1..5) {
                val on = entry?.mood == m
                Box(
                    Modifier.weight(1f).press {
                        store.update { val had = journal.find { it.d == t }; if (had != null) had.mood = m else journal.add(Journal(id = newId(), d = t, mood = m)) }
                    }.semantics { selected = on }.box(if (on) c.brand else c.soft, if (on) c.brand else c.line, 8.dp).heightIn(min = 44.dp),
                    Alignment.Center,
                ) { T(Moods[m], size = Size.xs, weight = FontWeight.SemiBold, color = if (on) c.brandInk else c.muted) }
            }
        }
        if (last != null && last.txt.isNotEmpty()) T("${dayLabel(last.d)}: ${last.txt.take(90)}${if (last.txt.length > 90) "..." else ""}", Modifier.padding(top = 10.dp), size = Size.md, color = c.muted)
    }
}

private fun moodName(m: Int) = Moods.getOrElse(m) { "" }

@Composable
fun JournalPage() {
    val s = board
    val ui = ui
    var q by remember { mutableStateOf("") }
    val list = s.journal.filter { "${it.txt} ${moodName(it.mood)}".lowercase().contains(q.lowercase()) }.sortedByDescending { it.d }
    val week = s.journal.filter { it.d >= ago(6) && it.mood != 0 }
    Stats(listOf("${s.journal.size}" to "Entries", (if (week.isEmpty()) "–" else num(week.sumOf { it.mood }.toDouble() / week.size)) to "Avg mood, 7 days", "${s.journal.count { it.txt.isNotEmpty() }}" to "With notes"))
    Card("Mood, last 14 days", "1 rough to 5 great") { Bars(lastDays(14) { k -> (s.journal.find { it.d == k }?.mood ?: 0).toDouble() }) }
    Input(q, { q = it }, "Search entries or moods", "Search journal")
    Card("Entries", "tap to edit") {
        if (list.isEmpty()) Empty("No entries.")
        list.forEach { e -> key(e.id) { ListRow(e.txt.ifEmpty { "No note" }, "${dayLabel(e.d)} · ${moodName(e.mood)}", { ui.openSheet("journal", id = e.id) }) } }
    }
}

/* ---------------- Health ---------------- */
private fun State.changeWater(by: Int) { val t = todayKey(); health.water[t] = maxOf(0, water(t) + by); syncWaterHabit() }

@Composable
private fun Steps() {
    val store = store
    val c = LocalColors.current
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(false, true).forEach { plus ->
            Box(
                Modifier.press(label = if (plus) "Add a glass" else "Remove a glass") { store.update { changeWater(if (plus) 1 else -1) } }
                    .box(if (plus) c.brand else c.soft, if (plus) c.brand else c.line, 12.dp).size(44.dp),
                Alignment.Center,
            ) { T(if (plus) "+" else "−", size = Size.xl, weight = FontWeight.SemiBold, color = if (plus) c.brandInk else c.ink) }
        }
    }
}

@Composable
fun HealthCard() {
    val s = board
    val c = LocalColors.current
    val t = todayKey()
    val w = s.water(t)
    val sleep = s.health.sleep[t]
    Card("Health", "Today") {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Row(verticalAlignment = Alignment.Bottom) {
                    T("$w", size = Size.xl, weight = FontWeight.Bold)
                    T(" / ${s.waterTarget} glasses", color = c.muted)
                }
                Box(Modifier.padding(top = 8.dp)) { Bar(w * 100.0 / s.waterTarget) }
            }
            Steps()
        }
        T("Sleep last night: " + if (sleep != null && sleep > 0) "${num(sleep)} h" else "not logged", Modifier.padding(top = 12.dp), size = Size.md, color = c.muted)
    }
}

@Composable
fun HealthPage() {
    val s = board
    val store = store
    val ui = ui
    val c = LocalColors.current
    val t = todayKey()
    val w = s.water(t)
    val sleep = lastDays(7) { s.health.sleep[it] ?: 0.0 }
    val slept = sleep.filter { it.v > 0 }
    var target by remember { mutableStateOf(s.waterTarget.toString()) }
    LaunchedEffect(s.waterTarget) { if (target.toIntOrNull() != s.waterTarget) target = s.waterTarget.toString() } // changed on another device
    val weights = s.weight.sortedBy { it.d }
    val tonight = s.health.sleep[t]

    Stats(listOf("$w/${s.waterTarget}" to "Glasses today", (if (tonight != null && tonight > 0) "${num(tonight)} h" else "–") to "Sleep last night", (weights.lastOrNull()?.let { "${num(it.v)} kg" } ?: "–") to "Weight"))
    Card("Water", "daily target ${s.waterTarget}") {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            T("$w", size = Size.xxl, weight = FontWeight.Bold)
            Steps()
        }
        Box(Modifier.padding(vertical = 12.dp)) { Bars(lastDays(7) { s.water(it).toDouble() }, target = s.waterTarget.toDouble()) }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            T("Daily target (glasses)", Modifier.weight(1f), size = Size.md, color = c.muted)
            Input(target, { v -> target = v; val n = v.toIntOrNull(); if (n != null && n in 1..30) store.update { waterTarget = n; syncWaterHabit() } }, "", "Daily water target", Modifier.width(80.dp), keyboard = KeyboardOptions(keyboardType = KeyboardType.Number), max = 2)
        }
    }
    Card("Sleep", if (slept.isEmpty()) "" else "avg ${num(slept.sumOf { it.v } / slept.size)} h") {
        Bars(sleep, { "${num(it)} h" }, target = 8.0)
        Btn("Log sleep", { ui.openSheet("sleep") }, Modifier.padding(top = 12.dp))
    }
    Card("Weight") {
        if (weights.size > 1) {
            LineChart(weights.map { it.v }, "kg")
            T("Change since first entry: ${num(weights.last().v - weights.first().v)} kg", Modifier.padding(vertical = 8.dp), size = Size.md, color = c.muted)
        }
        weights.reversed().take(5).forEach { x -> key(x.id) { ListRow(dayLabel(x.d), onClick = { ui.openSheet("weight", id = x.id) }) { T("${num(x.v)} kg", weight = FontWeight.SemiBold) } } }
        Btn("Log weight", { ui.openSheet("weight") }, Modifier.padding(top = 12.dp))
    }
}
