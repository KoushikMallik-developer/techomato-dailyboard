package com.techomato.dailyboard.widgets

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.techomato.dailyboard.app.AppStore
import com.techomato.dailyboard.data.*
import com.techomato.dailyboard.ui.*

fun AppStore.toggleTask(list: String, id: Long) = update { taskList(list).find { it.id == id }?.let { setTaskDone(it, if (it.x != 0) 0 else 1) } }

private fun open(l: List<Task>) = l.filter { it.x == 0 }.sortedWith(openOrder)

@Composable
fun TasksCard(list: String, title: String) {
    rememberNow()
    val store = store
    val o = open(board.taskList(list))
    Card(title, "${o.size} open") {
        if (o.isEmpty()) Empty("All clear.")
        o.take(4).forEach { t ->
            val d = dueTxt(t)
            key(t.id) { CheckRow(false, { store.toggleTask(list, t.id) }, "Mark done: ${t.t}", t.t, d.text, d.late) { PrioTag(t.p) } }
        }
        if (o.size > 4) MoreLink(list, o.size - 4)
    }
}

@Composable
fun TasksPage(list: String) {
    rememberNow()
    val s = board
    val store = store
    val ui = ui
    var tab by remember { mutableStateOf("open") }
    var text by remember { mutableStateOf("") }
    var q by remember { mutableStateOf("") }
    var sure by remember { mutableStateOf(false) }
    val all = s.taskList(list)
    val week = ago(6)
    fun match(t: Task) = t.t.lowercase().contains(q.lowercase())
    val o = open(all).filter(::match)
    val d = all.filter { it.x != 0 && match(it) }.sortedByDescending { it.f.orEmpty() }

    Stats(listOf("${open(all).size}" to "Open", "${all.count { isLate(it) }}" to "Overdue", "${all.count { it.x != 0 && it.f.orEmpty() >= week }}" to "Done, 7 days"))
    QuickAdd(text, { text = it }, {
        val t = text.trim()
        if (t.isNotEmpty()) { store.update { taskList(list).add(0, Task(id = newId(), t = t, c = todayKey())) }; text = "" }
    }, "Quick add a $list task")
    Seg(tab, listOf("open" to "Open", "done" to "Completed history"), { tab = it; sure = false })
    Input(q, { q = it }, "Search tasks", "Search tasks")
    Card {
        if (tab == "open") {
            if (o.isEmpty()) Empty("Nothing here.")
            o.forEach { t ->
                val dt = dueTxt(t)
                key(t.id) {
                    CheckRow(
                        false, { store.toggleTask(list, t.id) }, "Mark done: ${t.t}", t.t, dt.text.ifEmpty { "No due date" } + if (t.cal.isNotEmpty()) " · On calendar" else "", dt.late,
                        onClick = { ui.openSheet("task", list, t.id) },
                    ) { PrioTag(t.p) }
                }
            }
        } else if (d.isEmpty()) Empty("Nothing completed yet.") else {
            d.forEachIndexed { i, t ->
                if (i == 0 || d[i - 1].f != t.f) Day(dayLabel(t.f ?: todayKey()))
                key(t.id) {
                    CheckRow(true, { store.toggleTask(list, t.id) }, "Reopen: ${t.t}", t.t, "Added " + agoTxt(t.c), onClick = { ui.openSheet("task", list, t.id) }) { PrioTag(t.p) }
                }
            }
            // linked events of removed tasks are dropped by the store
            Btn(if (sure) "Confirm: remove ${d.size}" else "Clear completed", {
                if (!sure) sure = true else { store.update { taskList(list).removeAll { it.x != 0 } }; sure = false }
            }, Modifier.fillMaxWidth().padding(top = 16.dp), ghost = !sure, danger = sure)
        }
    }
}
