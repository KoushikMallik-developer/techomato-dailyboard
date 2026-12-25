package com.techomato.dailyboard.widgets

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.*
import com.techomato.dailyboard.data.State
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.techomato.dailyboard.data.*
import com.techomato.dailyboard.theme.LocalColors
import com.techomato.dailyboard.theme.Size
import com.techomato.dailyboard.ui.*
import kotlinx.coroutines.delay

private val Tones = mapOf("active" to "b", "idea" to "", "hold" to "m", "done" to "ok")
private val PrioName = mapOf("h" to "High", "m" to "Medium", "l" to "Low")
private fun rank(p: String) = when (p) { "h" -> 0; "l" -> 2; else -> 1 }
private fun due(d: String) = d.ifEmpty { "9999" }
private fun statusName(st: String) = Pst.find { it.first == st }?.second ?: st
private fun overdue(n: Int) = "$n overdue ${if (n == 1) "task" else "tasks"}"

@Composable
private fun ProjRow(p: Project, compact: Boolean = false) {
    val ui = ui
    val c = LocalColors.current
    val pct = pPct(p)
    val next = p.tasks.filter { it.x == 0 }.minByOrNull { due(it.due) }
    val health = phealth(p)
    Column(Modifier.fillMaxWidth().press { ui.openProject(p.id) }.padding(vertical = 8.dp), Arrangement.spacedBy(4.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            T(p.t, Modifier.weight(1f, fill = false), weight = FontWeight.SemiBold)
            if (p.pr == "h") Tag("High", "h")
            if (health != null && !compact) Tag(health.text, health.tone)
        }
        T(
            (if (p.tasks.isEmpty()) "No tasks yet" else "$pct% · ${p.tasks.count { it.x != 0 }}/${p.tasks.size} tasks") + if (p.due.isNotEmpty() && p.st != "done") " · ${dleft(p.due)}" else "",
            size = Size.xs, color = c.muted,
        )
        if (next != null && p.st != "done" && !compact) T("Next: ${next.t}", size = Size.xs, color = c.muted)
        Bar(pct.toDouble())
    }
}

@Composable
fun ProjCard() {
    val s = board
    val list = s.proj.filter { it.st == "active" }.sortedBy { due(it.due) }
    val late = s.proj.sumOf { pOver(it).size }
    Card("Projects", "${list.size} in progress") {
        if (list.isEmpty()) Empty("No project in progress.")
        list.take(3).forEach { key(it.id) { ProjRow(it) } }
        if (late > 0) T("$late overdue project ${if (late == 1) "task" else "tasks"}", size = Size.xs, color = LocalColors.current.bad)
    }
}

@Composable
private fun Head(title: String, small: String, action: Pair<String, () -> Unit>? = null) =
    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
            T(title, weight = FontWeight.SemiBold)
            T(small, size = Size.xs, color = LocalColors.current.muted)
        }
        if (action != null) LinkBtn(action.first, action.second, color = LocalColors.current.brandDeep)
    }

@Composable
private fun Detail(p: Project) {
    val s = board
    val store = store
    val ui = ui
    val c = LocalColors.current
    val uri = LocalUriHandler.current
    val id = p.id
    var update by remember { mutableStateOf("") }
    var task by remember { mutableStateOf("") }
    var delUp by remember { mutableStateOf(-1) } // the log entry waiting for a second tap to delete
    LaunchedEffect(delUp) { if (delUp >= 0) { delay(4000); delUp = -1 } }
    fun State.project() = proj.find { it.id == id }
    fun mut(f: Project.() -> Unit) = store.update { project()?.f() }

    val pct = pPct(p)
    val total = p.tasks.size
    val done = p.tasks.count { it.x != 0 }
    val health = phealth(p)
    val hours = pHours(p)
    val late = pOver(p).size
    val today = todayKey()
    val milestones = p.ms.sortedWith(compareBy<Milestone> { it.x }.thenBy { due(it.due) })
    val tasks = p.tasks.sortedWith(compareBy<ProjTask> { it.x }.thenBy { due(it.due) }.thenBy { rank(it.p) })
    val notes = s.notes.filter { it.pid == id && it.st == "on" }

    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        LinkBtn("‹ Projects", { ui.pview = "list" }, color = c.brandDeep)
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            LinkBtn("Duplicate", {
                var copy = 0L
                store.update {
                    val x = project() ?: return@update
                    val y = x.copy(
                        id = newId(), t = x.t + " (copy)", st = "idea", c = todayKey(), ups = mutableListOf(), time = mutableListOf(),
                        ms = x.ms.map { it.copy(id = newId(), x = 0) }.toMutableList(),
                        tasks = x.tasks.map { it.copy(id = newId(), x = 0, f = null, ptid = null) }.toMutableList(),
                        links = x.links.map { it.copy(id = newId()) }.toMutableList(),
                    )
                    proj.add(0, y)
                    copy = y.id
                }
                ui.pid = copy
            }, color = c.brandDeep)
            LinkBtn("Edit", { ui.openSheet("proj", id = id) }, color = c.brandDeep)
        }
    }
    T(p.t, size = Size.xxl, weight = FontWeight.Bold)
    Chips {
        Tag(statusName(p.st), Tones[p.st].orEmpty())
        Tag("${PrioName[p.pr] ?: "Medium"} priority", if (p.pr == "h") "h" else if (p.pr == "m") "m" else "")
        Tag(p.cat)
        if (health != null && p.st != "done") Tag(health.text, health.tone)
    }
    if (p.desc.isNotEmpty()) T(p.desc)
    Stats(
        listOf(
            "$pct%" to "Complete",
            (if (p.due.isEmpty()) "–" else if (dnum(p.due) < 0) "Late" else "${dnum(p.due)}") to if (p.due.isEmpty()) "No target" else "Days left",
            "${total - done}" to "Open tasks",
        ),
    )
    Bar(pct.toDouble())
    Note(
        (if (p.start.isNotEmpty()) "Started ${dayLabel(p.start)}. " else "") + (if (p.due.isNotEmpty()) "Target ${dayLabel(p.due)}. " else "") +
            (if (late > 0) "${overdue(late)}. " else "") + if (hours > 0) "${num(hours)} hours logged." else "",
    )
    Seg(p.st, Pst, { v -> mut { st = v } })

    Card {
        Head("Milestones", "${p.ms.count { it.x != 0 }}/${p.ms.size}", "Add" to { ui.openSheet("pms", id.toString()) })
        if (milestones.isEmpty()) Empty("No milestones. Add the big checkpoints.")
        milestones.forEach { m ->
            key(m.id) {
                CheckRow(
                    m.x != 0, { mut { ms.find { it.id == m.id }?.let { it.x = if (it.x != 0) 0 else 1 } } }, "${if (m.x != 0) "Reopen" else "Complete"}: ${m.t}", m.t,
                    if (m.due.isEmpty()) "" else if (m.x != 0) dayLabel(m.due) else dleft(m.due), onClick = { ui.openSheet("pms", id.toString(), m.id) },
                )
            }
        }
    }

    Card {
        Head("Tasks", "$done/$total done")
        if (tasks.isEmpty()) Empty("No tasks yet.")
        tasks.forEach { t ->
            val inPersonal = t.ptid != null && s.personal.any { it.id == t.ptid }
            val over = t.x == 0 && t.due.isNotEmpty() && t.due < today
            key(t.id) {
                CheckRow(
                    t.x != 0,
                    {
                        store.update {
                            val y = project()?.tasks?.find { it.id == t.id } ?: return@update
                            y.x = if (y.x != 0) 0 else 1
                            y.f = if (y.x != 0) todayKey() else null
                            personal.find { it.id == y.ptid }?.let { setTaskDone(it, y.x) }
                        }
                    },
                    "${if (t.x != 0) "Reopen" else "Complete"}: ${t.t}", t.t, if (t.due.isEmpty()) "" else if (over) dleft(t.due) else dayLabel(t.due), over,
                    onClick = { ui.openSheet("ptask", id.toString(), t.id) }, tag = if (t.p == "h" && t.x == 0) ({ Tag("High", "h") }) else null,
                )
                if (t.x == 0) Box(Modifier.padding(start = 34.dp, bottom = 4.dp)) {
                    if (inPersonal) T("In Personal tasks", size = Size.xs, color = c.muted)
                    else LinkBtn("Add to my tasks", {
                        store.update {
                            val y = project()?.tasks?.find { it.id == t.id } ?: return@update
                            val new = Task(id = newId(), t = y.t, p = y.p, due = y.due, c = todayKey())
                            personal.add(0, new)
                            y.ptid = new.id
                        }
                    }, color = c.brandDeep)
                }
            }
        }
        QuickAdd(task, { task = it }, {
            val v = task.trim()
            if (v.isNotEmpty()) {
                store.update { val new = newId(); project()?.tasks?.add(ProjTask(id = new, t = v)) }
                task = ""
            }
        }, "Add a task")
        if (total > 0 && done == total && p.st == "active") Btn("All tasks done. Mark project done", { mut { st = "done" } }, Modifier.fillMaxWidth().padding(top = 12.dp))
    }

    Card {
        Head("Time spent", "${num(hours)} h total", "Log time" to { ui.openSheet("ptime", id.toString()) })
        Bars(lastDays(7) { k -> p.time.filter { it.d == k }.sumOf { it.h } }, { "${num(it)} h" })
        p.time.sortedByDescending { it.d }.take(4).forEach { x ->
            key(x.id) { ListRow(x.t.ifEmpty { "Work session" }, dayLabel(x.d), { ui.openSheet("ptime", id.toString(), x.id) }) { T("${num(x.h)} h", weight = FontWeight.SemiBold) } }
        }
    }

    Card {
        Head("Notes", "${notes.size}", "New note" to {
            var new = 0L
            store.update {
                val x = project() ?: return@update
                if ("Projects" !in nfold) nfold.add("Projects")
                val n = Note(id = newId(), t = x.t + " notes", lab = "Projects", m = nowMillis(), pid = x.id)
                this.notes.add(0, n)
                new = n.id
            }
            ui.nfolder = "Projects"
            ui.openNote(new)
        })
        if (notes.isEmpty()) Empty("Keep project notes in the Notes widget.")
        notes.forEach { n -> key(n.id) { NoteRow(n) { ui.openNote(n.id) } } }
    }

    Card {
        Head("Links", "${p.links.size}", "Add" to { ui.openSheet("plink", id.toString()) })
        if (p.links.isEmpty()) Empty("Repos, docs, designs and references.")
        p.links.forEach { l ->
            key(l.id) {
                // only web links are opened: a synced value must not start other apps
                if (Regex("^https?://.*", RegexOption.IGNORE_CASE).matches(l.u)) Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    Box(Modifier.weight(1f).press { runCatching { uri.openUri(l.u) } }) { T(l.t.ifEmpty { l.u }, color = c.brandDeep) }
                    LinkBtn("Edit", { ui.openSheet("plink", id.toString(), l.id) })
                } else ListRow(l.t.ifEmpty { l.u }, onClick = { ui.openSheet("plink", id.toString(), l.id) }) { T("Not a web link", size = Size.xs, color = c.muted) }
            }
        }
    }

    Card {
        Head("Progress log", "${p.ups.size}")
        QuickAdd(update, { update = it }, {
            val v = update.trim()
            if (v.isNotEmpty()) { store.update { val id = newId(); project()?.ups?.add(Update(todayKey(), v, id)) }; update = "" }
        }, "What did you do today?")
        p.ups.withIndex().sortedByDescending { it.value.d }.forEach { (i, u) ->
            ListRow(u.t, dayLabel(u.d)) {
                LinkBtn(if (delUp == i) "Delete?" else "×", {
                    if (delUp != i) delUp = i else { mut { if (i < ups.size) ups.removeAt(i) }; delUp = -1 }
                }, a11y = "Delete log entry")
            }
        }
    }
}

private val Sorts = listOf("due" to "Target date", "pr" to "Priority", "prog" to "Progress", "new" to "Newest")

@Composable
fun ProjPage() {
    val s = board
    val store = store
    val ui = ui
    val c = LocalColors.current
    var filter by remember { mutableStateOf("All") }
    var q by remember { mutableStateOf("") }
    var mode by remember { mutableStateOf("list") }
    var sort by remember { mutableStateOf("due") }
    val open = if (ui.pview == "detail") s.proj.find { it.id == ui.pid } else null
    if (open != null) { key(open.id) { Detail(open) }; return }

    val week = ago(6)
    val late = s.proj.sumOf { pOver(it).size }
    val risk = s.proj.count { p -> phealth(p)?.text.let { it == "At risk" || it == "Overdue" } }
    val base = s.proj.filter { "${it.t} ${it.desc} ${it.cat}".lowercase().contains(q.lowercase()) }
    fun stage(p: Project) = when (p.st) { "active" -> 0; "idea" -> 1; "hold" -> 2; else -> 3 }
    val by: Comparator<Project> = when (sort) {
        "pr" -> compareBy { rank(it.pr) }
        "prog" -> compareByDescending { pPct(it) }
        "new" -> compareByDescending { it.id }
        else -> compareBy { due(it.due) }
    }
    val list = base.filter { filter == "All" || it.st == filter }.sortedWith(compareBy<Project> { stage(it) }.then(by))
    fun move(p: Project, step: Int) = store.update {
        val i = Pst.indexOfFirst { it.first == p.st } + step
        if (i in Pst.indices) proj.find { it.id == p.id }?.st = Pst[i].first
    }

    Stats(
        listOf(
            "${s.proj.count { it.st == "active" }}" to "In progress",
            "${s.proj.sumOf { p -> if (p.st == "done") 0 else p.tasks.count { it.x == 0 } }}" to "Open tasks",
            num(s.proj.sumOf { pHours(it, week) }) to "Hours this week",
        ),
    )
    if (late > 0 || risk > 0) Note(listOfNotNull(if (late > 0) overdue(late) else null, if (risk > 0) "$risk ${if (risk == 1) "project" else "projects"} at risk" else null).joinToString(" · "), c.bad)
    Seg(mode, listOf("list" to "List", "board" to "Board"), { mode = it })
    Input(q, { q = it }, "Search projects", "Search projects")
    if (mode == "board") Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp)) {
        Pst.forEachIndexed { i, (st, name) ->
            val column = base.filter { it.st == st }.sortedBy { due(it.due) }
            Column(Modifier.width(240.dp), Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { T(name, weight = FontWeight.SemiBold); T("${column.size}", color = c.muted) }
                if (column.isEmpty()) Empty("Empty")
                column.forEach { p ->
                    key(p.id) {
                        Card {
                            ProjRow(p, compact = true)
                            Row(Modifier.fillMaxWidth().padding(top = 8.dp), Arrangement.SpaceBetween) {
                                if (i > 0) LinkBtn("◀ ${Pst[i - 1].second}", { move(p, -1) }) else Spacer(Modifier.width(1.dp))
                                if (i < Pst.lastIndex) LinkBtn("${Pst[i + 1].second} ▶", { move(p, 1) })
                            }
                        }
                    }
                }
            }
        }
    } else {
        Chips {
            (listOf("All" to "All") + Pst).forEach { (k, l) -> Chip(l, { filter = k }, filter == k) }
            val at = Sorts.indexOfFirst { it.first == sort }
            Chip("Sort: ${Sorts[at].second}", { sort = Sorts[(at + 1) % Sorts.size].first })
        }
        Card {
            if (list.isEmpty()) Empty("No projects here. Tap Add.")
            list.forEach { key(it.id) { ProjRow(it) } }
        }
    }
}
