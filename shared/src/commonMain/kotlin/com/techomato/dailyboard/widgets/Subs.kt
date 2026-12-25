package com.techomato.dailyboard.widgets

import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import com.techomato.dailyboard.data.*
import com.techomato.dailyboard.ui.*

private fun price(s: State, x: Sub) = "${money(s, x.a)} / ${CycleName[x.cycle] ?: "month"}"

@Composable
private fun SubRow(x: Sub) {
    val s = board
    val ui = ui
    val n = dnum(x.next)
    ListRow(x.n, "${price(s, x)} · renews ${dayLabel(x.next)}", { ui.openSheet("sub", id = x.id) }) {
        Tag(if (n == 0) "Today" else if (n == 1) "Tomorrow" else "In ${n}d", if (n <= 7) "m" else "")
    }
}

@Composable
fun SubsCard() {
    val s = board
    val list = s.subs.filter { it.act != 0 }.sortedBy { it.next }
    Card("Subscriptions", if (list.isEmpty()) null else "${money(s, list.sumOf { perMonth(it) })} / month") {
        if (list.isEmpty()) Empty("No subscriptions yet.")
        list.take(3).forEach { key(it.id) { SubRow(it) } }
        if (list.size > 3) MoreLink("subs", list.size - 3)
    }
}

@Composable
fun SubsPage() {
    val s = board
    val ui = ui
    val active = s.subs.filter { it.act != 0 }.sortedBy { it.next }
    val off = s.subs.filter { it.act == 0 }
    Stats(listOf(money(s, active.sumOf { perMonth(it) }) to "Per month", money(s, active.sumOf { perYear(it) }) to "Per year", "${active.size}" to "Active"))
    Card("Active") {
        if (active.isEmpty()) Empty("No active subscriptions. Tap + Add.")
        active.forEach { key(it.id) { SubRow(it) } }
    }
    if (off.isNotEmpty()) Card("Cancelled", "saves ${money(s, off.sumOf { perYear(it) })} a year") {
        off.forEach { x -> key(x.id) { ListRow(x.n, price(s, x), { ui.openSheet("sub", id = x.id) }, done = true) } }
    }
    Note("Renewal dates move forward on their own. Nothing is added to Money automatically. You get a reminder the day before each renewal.")
}
