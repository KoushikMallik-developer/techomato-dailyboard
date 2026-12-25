// Documents, trips and medicines.
package com.techomato.dailyboard.widgets

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import com.techomato.dailyboard.data.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.techomato.dailyboard.app.AppStore
import com.techomato.dailyboard.data.*
import com.techomato.dailyboard.ui.*

/* ---------------- Documents and vehicle ---------------- */
@Composable
private fun DocRow(d: Doc, sub: String) {
    val ui = ui
    val n = dnum(d.exp)
    ListRow(d.n, sub, { ui.openSheet("doc", id = d.id) }) { Tag(if (n < 0) "Expired" else if (n == 0) "Today" else "${n}d left", if (n < 0) "h" else if (n <= d.lead) "m" else "") }
}

@Composable
fun DocsCard() {
    val list = board.docs.sortedBy { it.exp }
    val due = list.count { dnum(it.exp) <= it.lead }
    Card("Documents", if (due > 0) "$due need attention" else null) {
        if (list.isEmpty()) Empty("No documents yet.")
        list.take(3).forEach { key(it.id) { DocRow(it, "${it.kind} · ${dayLabel(it.exp)}") } }
        if (list.size > 3) MoreLink("docs", list.size - 3)
    }
}

@Composable
fun DocsPage() {
    val list = board.docs.sortedBy { it.exp }
    Stats(listOf("${list.size}" to "Tracked", "${list.count { dnum(it.exp) in 0..it.lead }}" to "Expiring soon", "${list.count { dnum(it.exp) < 0 }}" to "Expired"))
    Card("All documents") {
        if (list.isEmpty()) Empty("Add insurance, licence, PUC, warranty or passport. Tap + Add.")
        list.forEach { key(it.id) { DocRow(it, "${it.kind} · expires ${dayLabel(it.exp)}") } }
    }
    Note("You get a reminder at 09:00, the number of days before expiry that you chose for each one, and again on the day.")
}

/* ---------------- Trips ---------------- */
private fun packed(t: Trip) = "${t.items.count { it.x != 0 }}/${t.items.size} packed"
private fun ordered(list: List<Trip>): List<Trip> { val t = todayKey(); return list.sortedWith(compareBy<Trip> { it.to < t }.thenBy { it.from }) }
private fun span(t: Trip) = "${dayLabel(t.from)} to ${dayLabel(t.to)}"

@Composable
fun TripsCard() {
    val ui = ui
    val list = ordered(board.trips).filter { it.to >= todayKey() }
    Card("Trips", if (list.isEmpty()) null else "${list.size} coming up") {
        if (list.isEmpty()) Empty("No trips planned.")
        list.take(2).forEach { t ->
            val n = dnum(t.from)
            key(t.id) { ListRow(t.n, "${span(t)} · ${packed(t)}", { ui.openSheet("trip", id = t.id) }) { Tag(if (n <= 0) "Now" else "In ${n}d", if (n <= 7) "m" else "") } }
        }
        if (list.size > 2) MoreLink("trips", list.size - 2)
    }
}

@Composable
fun TripsPage() {
    val s = board
    val store = store
    val ui = ui
    val list = ordered(s.trips)
    if (list.isEmpty()) { Card("Trips") { Empty("No trips yet. Tap + Add.") }; return }
    list.forEach { t ->
        key(t.id) {
            Card(t.n, span(t)) {
                if (t.budget > 0) Column(Modifier.padding(bottom = 8.dp), Arrangement.spacedBy(6.dp)) {
                    Bar(t.spent / t.budget * 100, if (t.spent > t.budget) "bad" else "")
                    Note("${money(s, t.spent)} of ${money(s, t.budget)} budget")
                }
                if (t.items.isEmpty()) Empty("No packing items.")
                t.items.forEach { i ->
                    key(i.id) {
                        CheckRow(
                            i.x != 0, { store.update { trips.find { it.id == t.id }?.items?.find { it.id == i.id }?.let { it.x = if (it.x != 0) 0 else 1 } } },
                            "${if (i.x != 0) "Unpack" else "Packed"}: ${i.t}", i.t, onClick = { ui.openSheet("titem", t.id.toString(), i.id) },
                        )
                    }
                }
                Row(Modifier.padding(top = 12.dp), Arrangement.spacedBy(8.dp)) {
                    Btn("Add item", { ui.openSheet("titem", t.id.toString()) }, ghost = true, small = true)
                    Btn("Edit trip", { ui.openSheet("trip", id = t.id) }, ghost = true, small = true)
                }
            }
        }
    }
}

/* ---------------- Medicines ---------------- */
private fun times(m: Med) = listOf(m.t1, m.t2, m.t3).filter { it.isNotEmpty() }.distinct().sorted() // the same time twice counts once
private fun label(m: Med) = if (m.dose.isNotEmpty()) "${m.n} · ${m.dose}" else m.n

class Dose(val med: Med, val time: String, val on: Boolean)

/** Today's doses, earliest first. */
fun State.doses(): List<Dose> {
    val k = todayKey()
    return meds.filter { it.act != 0 }.flatMap { m -> times(m).map { Dose(m, it, m.taken[k]?.contains(it) == true) } }.sortedBy { it.time }
}

fun AppStore.takeDose(id: Long, time: String) = update {
    val m = meds.find { it.id == id } ?: return@update
    val list = m.taken.getOrPut(todayKey()) { mutableListOf() }
    if (!list.remove(time)) list.add(time)
    val old = ago(14)
    m.taken.keys.filter { it < old }.forEach { m.taken.remove(it) } // keep two weeks
}

@Composable
private fun DoseRow(x: Dose) {
    val store = store
    key(x.med.id, x.time) { CheckRow(x.on, { store.takeDose(x.med.id, x.time) }, "${if (x.on) "Not taken" else "Taken"}: ${x.med.n} at ${x.time}", label(x.med), x.time) }
}

@Composable
fun MedsCard() {
    val slots = board.doses()
    Card("Medicines", if (slots.isEmpty()) null else "${slots.count { it.on }}/${slots.size} taken today") {
        if (slots.isEmpty()) Empty("No medicines yet.")
        slots.take(4).forEach { DoseRow(it) }
        if (slots.size > 4) MoreLink("meds", slots.size - 4)
    }
}

@Composable
fun MedsPage() {
    val s = board
    val ui = ui
    val slots = s.doses()
    Card("Today", if (slots.isEmpty()) null else "${slots.count { it.on }}/${slots.size} taken") {
        if (slots.isEmpty()) Empty("No doses today.")
        slots.forEach { DoseRow(it) }
    }
    Card("All medicines") {
        if (s.meds.isEmpty()) Empty("Tap + Add.")
        s.meds.forEach { m ->
            key(m.id) { ListRow(label(m), times(m).joinToString(", "), { ui.openSheet("med", id = m.id) }, done = m.act == 0, right = if (m.act != 0) null else ({ Tag("Paused") })) }
        }
    }
    Note("You get phone reminders for your next few days of doses. Ticking a dose cancels its reminder. Open the app every couple of days to keep them coming.")
}
