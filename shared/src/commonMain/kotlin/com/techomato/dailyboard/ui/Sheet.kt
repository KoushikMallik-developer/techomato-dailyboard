// The bottom sheet: the quick-add menu and every add/edit form.
package com.techomato.dailyboard.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.techomato.dailyboard.app.LocalStore
import com.techomato.dailyboard.app.LocalUi
import com.techomato.dailyboard.app.SheetReq
import com.techomato.dailyboard.data.*
import com.techomato.dailyboard.theme.LocalColors
import com.techomato.dailyboard.theme.LocalLayout
import com.techomato.dailyboard.theme.edge
import com.techomato.dailyboard.theme.Size

/** Quick add menu: (type, ctx, label, widget whose icon is used). */
private val Quick = listOf(
    listOf("task", "personal", "Personal task", "personal"), listOf("task", "office", "Office task", "office"), listOf("spend", "", "Expense or income", "spend"),
    listOf("event", "", "Event", "calendar"), listOf("date", "", "Yearly date", "dates"), listOf("alarm", "", "Alarm", "alarms"), listOf("note", "", "Note", "notes"),
    listOf("learn", "", "Learning item", "learn"), listOf("proj", "", "Project", "proj"), listOf("watch", "", "Movie or series", "watch"),
    listOf("journal", "", "Journal entry", "journal"), listOf("shop", "", "Shopping item", "shop"), listOf("sub", "", "Subscription", "subs"),
    listOf("doc", "", "Document expiry", "docs"), listOf("trip", "", "Trip", "trips"), listOf("med", "", "Medicine", "meds"), listOf("habit", "", "New habit", "habits"),
    listOf("goal", "", "New goal", "goals"), listOf("sleep", "", "Log sleep", "health"), listOf("weight", "", "Log weight", "health"),
)

@Composable
fun SheetHost() {
    val ui = LocalUi.current
    val req = ui.sheet ?: return
    val c = LocalColors.current
    Dialog(onDismissRequest = ui::dismissSheet, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val tall = maxHeight * 0.88f
            // a plain click target rather than a button, so screen readers go to the Close link instead
            Box(Modifier.fillMaxSize().background(Color(0x8C0A111E)).clickable(remember { MutableInteractionSource() }, null, onClick = ui::dismissSheet))
            val rise = remember { Animatable(1f) }
            LaunchedEffect(Unit) { rise.animateTo(0f, tween(300)) }
            val top = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
            Column(
                Modifier.align(Alignment.BottomCenter).graphicsLayer { translationY = rise.value * size.height }
                    .widthIn(max = LocalLayout.current.sheetW).fillMaxWidth().heightIn(max = tall).clip(top).background(c.card)
                    .clickable(remember { MutableInteractionSource() }, null) {} // taps on the sheet must not reach the backdrop
                    .imePadding().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 18.dp),
            ) {
                Box(Modifier.align(Alignment.CenterHorizontally).padding(top = 4.dp, bottom = 12.dp).size(38.dp, 4.dp).clip(RoundedCornerShape(2.dp)).background(c.line))
                if (ui.asking) Discard()
                if (req.type == "menu") QuickMenu() else if (hasForm(req.type)) key(req) { FormView(req) }
            }
        }
    }
}

/** Shown above the form, outside its scroll, when the sheet was dismissed with text typed. */
@Composable
private fun Discard() {
    val ui = LocalUi.current
    val c = LocalColors.current
    Column(
        Modifier.fillMaxWidth().padding(bottom = 12.dp).box(c.badSoft, c.bad, 12.dp).semantics { liveRegion = LiveRegionMode.Assertive }.padding(12.dp),
        Arrangement.spacedBy(8.dp),
    ) {
        T("Throw away what you typed?", weight = FontWeight.SemiBold, color = c.bad)
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            Btn("Keep editing", { ui.asking = false }, Modifier.weight(1f), ghost = true, small = true)
            Btn("Discard", ui::closeSheet, Modifier.weight(1f), danger = true, small = true)
        }
    }
}

@Composable
private fun QuickMenu() {
    val ui = LocalUi.current
    val store = LocalStore.current
    val c = LocalColors.current

    @Composable
    fun tile(icon: String, label: String, modifier: Modifier, onClick: () -> Unit) =
        Row(
            modifier.press(onClick = onClick).clip(RoundedCornerShape(12.dp)).background(c.soft).heightIn(min = 48.dp).padding(12.dp),
            Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
        ) { Icon(icon, 18.dp, c.brand); T(label, size = Size.md, weight = FontWeight.Medium) }

    Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        T("Quick add", size = Size.lg, weight = FontWeight.Bold)
        LinkBtn("Close", ui::closeSheet)
    }
    val entries = Quick + listOf(listOf("water", "", "Water +1", ""))
    Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
        entries.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                pair.forEach { (type, ctx, label, widget) ->
                    tile(Widgets[widget]?.icon ?: "water-outline", label, Modifier.weight(1f)) {
                        when (type) {
                            "note" -> {
                                var id = 0L
                                store.update { id = newNote("All").id }
                                ui.closeSheet(); ui.nview = "edit"; ui.nid = id; ui.open("notes")
                            }
                            "water" -> { store.update { val t = todayKey(); health.water[t] = water(t) + 1; syncWaterHabit() }; ui.closeSheet() }
                            else -> ui.openSheet(type, ctx)
                        }
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

private val Weekday = listOf("Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday")

@Composable
private fun FormView(req: SheetReq) {
    val store = LocalStore.current
    val ui = LocalUi.current
    val state = store.state ?: return
    // made once per sheet: a sync arriving while you type must not reset the fields
    val form = remember { Form.open(state, req.type, req.ctx, req.id, ui.day, ui.slot) }
    val values = remember { mutableStateMapOf<String, Any>().apply { putAll(form.values) } }
    var bad by remember { mutableStateOf<Pair<String, String>?>(null) }
    var fails by remember { mutableStateOf(0) }
    var sure by remember { mutableStateOf(false) }
    val c = LocalColors.current
    val fields = remember { mutableMapOf<String, BringIntoViewRequester>() }
    val dirty = values.toMap() != form.values
    SideEffect { ui.unsaved = dirty } // a tap outside or Back then asks before throwing the text away
    // the message sits under its field, which may be scrolled out of sight above the Save button
    LaunchedEffect(fails) { if (fails > 0) { withFrameNanos { }; bad?.let { fields[it.first]?.bringIntoView() } } }

    Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            T(form.heading, size = Size.lg, weight = FontWeight.Bold)
            LinkBtn("Cancel", ui::closeSheet)
        }
        form.fields.forEach { f ->
            Column(Modifier.bringIntoViewRequester(fields.getOrPut(f.n) { BringIntoViewRequester() }), Arrangement.spacedBy(6.dp)) {
                T(f.l + if (f.req) " *" else "", size = Size.xs, color = c.muted)
                FieldInput(f, values)
                bad?.takeIf { it.first == f.n }?.let { T(it.second, Modifier.semantics { liveRegion = LiveRegionMode.Assertive }, size = Size.xs, color = c.bad) }
            }
        }
        Btn(if (form.id.isNotEmpty()) "Save changes" else "Save", {
            var error: Pair<String, String>? = null
            store.update { error = form.save(this, values) }
            bad = error
            if (error == null) ui.closeSheet() else fails++
        }, Modifier.fillMaxWidth())
        val linked = if (form.isTaskEvent) state.events.find { it.id.toString() == form.id }?.let { state.taskOf(it) } else null
        if (linked != null) {
            Note("This event is linked to a task. Changes here update the task.")
            Btn(if (linked.x != 0) "Reopen linked task" else "Mark linked task done", {
                store.update { events.find { it.id.toString() == form.id }?.let { e -> taskOf(e)?.let { setTaskDone(it, if (it.x != 0) 0 else 1) } } }
                ui.closeSheet()
            }, Modifier.fillMaxWidth(), ghost = true)
        }
        if (form.canDelete) Btn(if (sure) "Tap again to delete" else "Delete", {
            if (!sure) sure = true else { store.update { form.delete(this) }; ui.closeSheet() }
        }, Modifier.fillMaxWidth(), ghost = !sure, danger = sure)
    }
}

@Composable
private fun FieldInput(f: Field, values: MutableMap<String, Any>) {
    val text = values[f.n]?.toString().orEmpty()
    fun set(v: Any) { values[f.n] = v }
    when (f.t) {
        Kind.Rep -> {
            val digits = if (text == "d") "0123456" else if (text.startsWith("D")) text.drop(1) else ""
            fun fromDigits(d: String) = if (d.length == 7) "d" else if (d.isNotEmpty()) "D$d" else "" // every day chosen = daily, none = does not repeat
            Chips {
                Chip("Every day", { set(if (text == "d") "" else "d") }, text == "d")
                Chip("Every week", { set(if (text == "w") "" else "w") }, text == "w")
            }
            Chips {
                listOf("S", "M", "T", "W", "T", "F", "S").forEachIndexed { i, l ->
                    val n = i.digitToChar()
                    val on = n in digits
                    Chip(l, { set(fromDigits((if (on) digits.filter { it != n } else digits + n).toList().distinct().sorted().joinToString(""))) }, on, a11y = Weekday[i])
                }
            }
            if (text == "m" || text == "y") Note("Repeats every ${if (text == "m") "month" else "year"} now. Pick a day or Every day or Every week to change it.")
            Note("Pick the days it repeats on. Leave everything unselected to not repeat.")
        }
        Kind.Sel -> Chips { f.o.forEach { (v, l) -> Chip(l, { set(v.toString()) }, text == v.toString()) } }
        Kind.Days -> {
            @Suppress("UNCHECKED_CAST")
            val days = values[f.n] as List<Int>
            Chips { Days.forEachIndexed { i, d -> Chip(d, { set(if (i in days) days - i else (days + i).sorted()) }, i in days) } }
            Chips { Chip("Every day", { set(if (days.size == 7) emptyList() else (0..6).toList()) }, days.size == 7) }
            Note("Leave all unselected to ring once.")
        }
        Kind.Date, Kind.Time -> {
            val time = f.t == Kind.Time
            DateTimeInput(time, text, { set(it) }, f.l, if (time) "Pick a time" else "Pick a date")
            if (time && !f.req) Chips { Chip("Clear", { set("") }) }
            if (!time) Chips {
                Chip("Today", { set(todayKey()) })
                Chip("Tomorrow", { set(dk(1)) })
                Chip("Next week", { set(dk(7)) })
                if (!f.req) Chip("Clear", { set("") })
            }
        }
        else -> Input(
            text, { set(it) }, "", f.l,
            keyboard = KeyboardOptions(keyboardType = if (f.t == Kind.Num) KeyboardType.Decimal else KeyboardType.Text),
            lines = if (f.t == Kind.Area) 4 else 1,
            max = if (f.t == Kind.Area) 600 else if (f.n == "u") 2000 else 80, // "u" is a web address
        )
    }
}

/** Date or time field that opens the system picker. The board keeps YYYY-MM-DD and 24-hour HH:MM. In a browser it is typed. */
@Composable
fun DateTimeInput(time: Boolean, value: String, onChange: (String) -> Unit, label: String, placeholder: String) {
    val picker = LocalStore.current.picker
    val c = LocalColors.current
    if (picker == null) {
        Input(value, onChange, if (time) "HH:MM" else "YYYY-MM-DD", label, max = 10)
        return
    }
    val shown = if (time || value.isEmpty()) value else fromKey(value).let { it.said("EEEdMMMy", "${it.weekdayName.take(3)}, ${it.day} ${it.monthName.take(3)} ${it.year}") }
    Box(
        Modifier.fillMaxWidth().press(label = "$label: ${shown.ifEmpty { "not set" }}. Change") { picker(time, value, onChange) }
            .box(c.soft, c.edge, 8.dp).heightIn(min = 44.dp).padding(horizontal = 12.dp, vertical = 10.dp),
        Alignment.CenterStart,
    ) { T(shown.ifEmpty { placeholder }, color = if (value.isEmpty()) c.muted else c.ink) }
}
