package com.techomato.dailyboard.widgets

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import com.techomato.dailyboard.data.State
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import com.techomato.dailyboard.data.*
import com.techomato.dailyboard.theme.LocalColors
import com.techomato.dailyboard.theme.LocalFont
import com.techomato.dailyboard.theme.Size
import com.techomato.dailyboard.ui.*
import kotlinx.coroutines.delay

/** One note in a list: bold title, then time and a snippet. */
@Composable
fun NoteRow(n: Note, folder: Boolean = false, onOpen: () -> Unit) {
    val c = LocalColors.current
    Column(Modifier.fillMaxWidth().press(onClick = onOpen).heightIn(min = 44.dp).padding(vertical = 8.dp), Arrangement.spacedBy(2.dp)) {
        T(ntitle(n), weight = FontWeight.SemiBold)
        T((if (n.rem.isNotEmpty() && n.st == "on") "⏰ " else "") + nstamp(n) + "  " + nsnip(n), size = Size.xs, color = c.muted, lines = 1)
        if (folder) T(n.lab, size = Size.xs, color = c.brandDeep)
    }
}

@Composable
fun NotesCard() {
    val ui = ui
    val list = board.notes.filter { it.st == "on" }.sortedWith(compareByDescending<Note> { it.pin }.thenByDescending { it.m })
    Card("Notes", "${list.size} ${if (list.size == 1) "note" else "notes"}") {
        if (list.isEmpty()) Empty("No notes yet.")
        list.take(3).forEach { n -> key(n.id) { NoteRow(n) { ui.openNote(n.id) } } }
        if (list.size > 3) MoreLink("notes", list.size - 3)
    }
}

@Composable
private fun NoteBar(left: String, onLeft: () -> Unit, content: @Composable RowScope.() -> Unit = {}) =
    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        LinkBtn("‹ $left", onLeft, color = LocalColors.current.brandDeep)
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), content = content)
    }

/** Text typed straight onto the page: no box. */
@Composable
private fun Bare(
    value: String, onChange: (String) -> Unit, placeholder: String, label: String, modifier: Modifier = Modifier,
    size: TextUnit = Size.base, weight: FontWeight = FontWeight.Normal, lines: Int = 1, max: Int, strike: Boolean = false,
    onDone: (() -> Unit)? = null,
) {
    val c = LocalColors.current
    BasicTextField(
        value, { if (it.length <= max || it.length < value.length) onChange(it) }, modifier.semantics { contentDescription = label },
        textStyle = TextStyle(color = c.ink, fontSize = size, fontWeight = weight, fontFamily = LocalFont.current, textDecoration = if (strike) TextDecoration.LineThrough else null),
        cursorBrush = SolidColor(c.brand),
        singleLine = lines == 1, minLines = lines,
        keyboardOptions = if (onDone != null) KeyboardOptions(imeAction = ImeAction.Next) else KeyboardOptions.Default,
        keyboardActions = KeyboardActions(onNext = { onDone?.invoke() }),
        decorationBox = { field -> Box { if (value.isEmpty()) T(placeholder, size = size, weight = weight, color = c.muted); field() } },
    )
}

@Composable
private fun Editor(id: Long) {
    val c = LocalColors.current
    val s = board
    val store = store
    val ui = ui
    val n = s.notes.find { it.id == id } ?: return
    var menu by remember { mutableStateOf(false) }
    var title by remember(n.t) { mutableStateOf(n.t) } // keyed: a synced change replaces what is shown
    var body by remember(n.body) { mutableStateOf(n.body) }

    // Typing is saved 500 ms after the last key, not on every key: each save copies the board. Other edits flush it first so they apply in order.
    val queue = remember { mutableListOf<(Note) -> Unit>() }
    var typed by remember { mutableStateOf(0) }
    fun State.note() = notes.find { it.id == id }
    fun flush() {
        if (queue.isEmpty()) return
        val pending = queue.toList()
        queue.clear()
        store.update { note()?.let { x -> pending.forEach { it(x) }; x.m = nowMillis() } }
    }
    val latest by rememberUpdatedState(::flush)
    DisposableEffect(Unit) {
        val leave: () -> Unit = { latest() }
        store.beforeLeave.add(leave)
        onDispose { // leaving the editor, by any way, saves what is waiting and drops an empty note
            store.beforeLeave.remove(leave)
            latest()
            fun Note.empty() = this.id == id && t.isBlank() && body.isBlank() && items.isEmpty()
            if (store.state?.notes?.any { it.empty() } == true) store.update { notes.removeAll { it.empty() } }
        }
    }
    LaunchedEffect(typed) { if (typed > 0) { delay(500); latest() } }
    fun mut(f: State.(Note) -> Unit) { flush(); store.update { note()?.let { f(it); it.m = nowMillis() } } }
    fun later(f: (Note) -> Unit) { queue.add(f); typed++ }

    val back = when (ui.nfolder) { "Trash" -> "Recently Deleted"; "All" -> "Notes"; else -> ui.nfolder }
    val hasTask = n.tkid != null && s.personal.any { it.id == n.tkid }
    NoteBar(back, { ui.nview = "list" }) {
        LinkBtn(if (n.pin != 0) "Unpin" else "Pin", { mut { it.pin = if (it.pin != 0) 0 else 1 } }, color = c.brandDeep)
        LinkBtn("Checklist", { mut { it.items.add(NoteItem(id = newId())) } }, color = c.brandDeep)
        LinkBtn("More", { menu = !menu }, color = c.brandDeep)
    }
    if (menu) Card {
        T("Folder", size = Size.xs, color = c.muted)
        Chips { s.nfold.forEach { f -> Chip(f, { mut { it.lab = f } }, f == n.lab) } }
        T("Remind me on", Modifier.padding(top = 12.dp, bottom = 6.dp), size = Size.xs, color = c.muted)
        DateTimeInput(false, n.rem, { v -> mut { it.rem = v } }, "Reminder date", "No reminder")
        Box(Modifier.padding(top = 6.dp)) {
            Chips {
                Chip("Today", { mut { it.rem = todayKey() } })
                Chip("Clear", { mut { it.rem = "" } })
            }
        }
        if (n.rem.isNotEmpty()) Note("Reminder: ${n.rem}")
        Column(Modifier.padding(top = 12.dp)) {
            Chips {
                Btn("Duplicate", {
                    flush()
                    store.update {
                        val x = note() ?: return@update
                        notes.add(0, x.copy(id = newId(), t = x.t + " (copy)", pin = 0, tkid = null, m = nowMillis(), items = x.items.map { it.copy() }.toMutableList()))
                    }
                    ui.nview = "list"
                }, ghost = true)
                Btn(if (hasTask) "Task added" else "Make a task", {
                    flush()
                    if (!hasTask) store.update {
                        val x = note() ?: return@update
                        val t = Task(id = newId(), t = ntitle(x), due = x.rem, c = todayKey())
                        personal.add(0, t)
                        x.tkid = t.id
                    }
                }, ghost = true)
                Btn("Delete note", { mut { it.st = "trash"; it.tr = nowMillis(); it.pin = 0 }; ui.nview = "list" }, danger = true)
            }
        }
    }
    val at = localOf(n.m)
    Note("${at.date.said("dMMMMy", "${at.date.day} ${MonthNames[at.date.month.ordinal]} ${at.date.year}")}, ${clock(at)} · ${nwords(n)} words", center = true)
    Bare(title, { v -> title = v; later { it.t = v } }, "Title", "Title", Modifier.fillMaxWidth(), Size.xxl, FontWeight.Bold, max = 120)
    Bare(body, { v -> body = v; later { it.body = v } }, "Note", "Note text", Modifier.fillMaxWidth().heightIn(min = 160.dp), lines = 6, max = 8000)
    n.items.forEachIndexed { i, item ->
        key(n.items.size, i) { // adding or removing a line reloads the texts from the note
            var text by remember(item.t) { mutableStateOf(item.t) }
            Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Check(item.x != 0, { mut { it.items.getOrNull(i)?.let { line -> line.x = if (line.x != 0) 0 else 1 } } }, "${if (item.x != 0) "Uncheck" else "Check"} item ${i + 1}")
                Bare(
                    text, { v -> text = v; later { it.items.getOrNull(i)?.t = v } }, "List item", "Checklist item ${i + 1}",
                    Modifier.weight(1f).alpha(if (item.x != 0) 0.6f else 1f), max = 120, strike = item.x != 0,
                    onDone = { mut { if (i < it.items.size) { if (it.items[i].t.isNotBlank()) it.items.add(i + 1, NoteItem(id = newId())) else it.items.removeAt(i) } } },
                )
                LinkBtn("×", { mut { if (i < it.items.size) it.items.removeAt(i) } }, a11y = "Remove item ${i + 1}")
            }
        }
    }
    if (n.items.isNotEmpty()) LinkBtn("+ Add item", { mut { it.items.add(NoteItem(id = newId())) } }, color = c.brandDeep)
}

@Composable
fun NotesPage() {
    val s = board
    val store = store
    val ui = ui
    val c = LocalColors.current
    var q by remember { mutableStateOf("") }
    var folderName by remember { mutableStateOf("") }
    var sure by remember { mutableStateOf("") }
    val live = s.notes.filter { it.st == "on" }
    val gone = s.notes.filter { it.st == "trash" }
    val folder = ui.nfolder
    fun newOne() { var id = 0L; store.update { id = newNote(folder).id }; ui.nview = "edit"; ui.nid = id }

    if (ui.nview == "edit" && s.notes.any { it.id == ui.nid }) { key(ui.nid) { Editor(ui.nid) }; return }

    if (ui.nview != "folders") {
        val trash = folder == "Trash"
        val list = (if (trash) gone else live.filter { folder == "All" || it.lab == folder })
            .filter { n -> "${n.t} ${n.body} ${n.items.joinToString(" ") { it.t }} ${n.lab}".lowercase().contains(q.lowercase()) }
            .sortedWith(compareByDescending<Note> { if (trash) 0 else it.pin }.thenByDescending { it.m })
        NoteBar("Folders", { ui.nview = "folders"; q = "" }) {
            if (!trash) LinkBtn("New note", ::newOne, color = c.brandDeep)
            else if (gone.isNotEmpty()) LinkBtn(if (sure == "all") "Tap again to delete all" else "Delete All", {
                if (sure != "all") sure = "all" else { store.update { notes.removeAll { it.st == "trash" } }; sure = "" }
            }, color = c.brandDeep)
        }
        T(if (trash) "Recently Deleted" else if (folder == "All") "All Notes" else folder, size = Size.xxl, weight = FontWeight.Bold)
        Input(q, { q = it }, "Search", "Search notes")
        if (list.isEmpty()) Card { Empty(if (trash) "No deleted notes." else "No notes.") }
        list.forEachIndexed { i, n ->
            val group = if (trash) "" else ngroup(n)
            if (group.isNotEmpty() && (i == 0 || ngroup(list[i - 1]) != group)) T(group, Modifier.padding(top = 8.dp), size = Size.xs, weight = FontWeight.SemiBold, color = c.muted)
            key(n.id) {
                Card {
                    if (trash) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                        T(ntitle(n), Modifier.weight(1f))
                        LinkBtn("Recover", { store.update { notes.find { it.id == n.id }?.let { it.st = "on"; it.m = nowMillis() } } }, color = c.brandDeep)
                        LinkBtn(if (sure == "n${n.id}") "Sure?" else "Delete", {
                            if (sure != "n${n.id}") sure = "n${n.id}" else { store.update { notes.removeAll { it.id == n.id } }; sure = "" }
                        }, color = c.bad)
                    } else NoteRow(n, folder == "All") { ui.openNote(n.id) }
                }
            }
        }
        Note("${list.size} ${if (list.size == 1) "Note" else "Notes"}" + if (trash) ". Notes are deleted for good after 30 days." else "", center = true)
        if (!trash && folder != "All" && folder != "Notes") Btn(if (sure == "f") "Tap again to delete this folder and its notes" else "Delete folder", {
            if (sure != "f") sure = "f" else {
                store.update {
                    notes.forEach { if (it.lab == folder && it.st == "on") { it.st = "trash"; it.tr = nowMillis(); it.pin = 0 } }
                    nfold.remove(folder)
                }
                ui.nview = "folders"; ui.nfolder = "All"; sure = ""
            }
        }, Modifier.fillMaxWidth(), ghost = sure != "f", danger = sure == "f")
        return
    }

    @Composable
    fun row(label: String, count: Int, to: String) = Row(
        Modifier.fillMaxWidth().press { ui.nfolder = to; ui.nview = "list"; q = "" }.heightIn(min = 44.dp), Arrangement.SpaceBetween, Alignment.CenterVertically,
    ) {
        T(label, weight = FontWeight.Medium)
        T("$count ›", color = c.muted)
    }
    T("Folders", size = Size.xxl, weight = FontWeight.Bold)
    Card {
        row("All Notes", live.size, "All")
        s.nfold.forEach { f -> key(f) { row(f, live.count { it.lab == f }, f) } }
        row("Recently Deleted", gone.size, "Trash")
    }
    QuickAdd(folderName, { folderName = it }, {
        val v = folderName.trim()
        if (v.isNotEmpty()) { store.update { if (v !in nfold) nfold.add(v) }; folderName = "" }
    }, "New folder name")
    Btn("New note", ::newOne, Modifier.fillMaxWidth())
}
