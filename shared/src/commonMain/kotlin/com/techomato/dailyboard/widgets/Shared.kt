package com.techomato.dailyboard.widgets

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.techomato.dailyboard.app.AppStore
import com.techomato.dailyboard.app.LocalStore
import com.techomato.dailyboard.app.LocalUi
import com.techomato.dailyboard.app.UiState
import com.techomato.dailyboard.data.State
import com.techomato.dailyboard.data.now
import com.techomato.dailyboard.theme.LocalColors
import com.techomato.dailyboard.theme.Size
import com.techomato.dailyboard.ui.*
import kotlinx.coroutines.delay
import kotlinx.datetime.LocalDateTime

val store: AppStore @Composable get() = LocalStore.current
val ui: UiState @Composable get() = LocalUi.current
/** The board. Screens only show once it has loaded. */
val board: State @Composable get() = LocalStore.current.state!!

/** The current time, redrawn every half minute. */
@Composable
fun rememberNow(): LocalDateTime {
    var t by remember { mutableStateOf(now()) }
    LaunchedEffect(Unit) { while (true) { delay(30_000); t = now() } }
    return t
}

/** A system setting that can change behind the app's back, read again every second while shown. */
@Composable
fun rememberPolled(read: () -> Boolean): Boolean {
    var value by remember { mutableStateOf(read()) }
    LaunchedEffect(Unit) { while (true) { delay(1000); value = read() } }
    return value
}

fun UiState.openNote(id: Long) { nview = "edit"; nid = id; open("notes") }
fun UiState.openProject(id: Long) { pview = "detail"; pid = id; open("proj") }

@Composable
fun PrioTag(p: String) = Tag(if (p == "h") "High" else if (p == "m") "Med" else "Low", if (p == "h") "h" else if (p == "m") "m" else "")

/** Checkbox, tappable title, optional tag, and a sub line. The pattern behind every to-do style list. */
@Composable
fun CheckRow(
    on: Boolean, onToggle: () -> Unit, label: String, title: String, sub: String = "", late: Boolean = false,
    onClick: (() -> Unit)? = null, tag: (@Composable () -> Unit)? = null,
) {
    val c = LocalColors.current
    Row(Modifier.fillMaxWidth().divider(c.line).heightIn(min = 44.dp).padding(vertical = 10.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Check(on, onToggle, label)
        Column(Modifier.weight(1f).then(if (onClick != null) Modifier.press(onClick = onClick) else Modifier)) {
            T(title, weight = FontWeight.Medium, color = if (on) c.muted else c.ink, strike = on)
            if (sub.isNotEmpty()) T(sub, size = Size.xs, color = if (late) c.bad else c.muted)
        }
        tag?.invoke()
    }
}

@Composable
fun MoreLink(to: String, n: Int) {
    val ui = ui
    Box(Modifier.press(label = "Show $n more") { ui.open(to) }.padding(vertical = 4.dp)) { T("+ $n more", size = Size.xs, color = LocalColors.current.brandDeep) }
}

/** A title with its percent on the right and a progress bar under it. */
@Composable
fun ProgressRow(title: String, pct: Double) = Column(Modifier.padding(top = 8.dp), Arrangement.spacedBy(6.dp)) {
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
        T(title, Modifier.weight(1f), weight = FontWeight.Medium)
        T("${kotlin.math.round(pct).toInt()}%", size = Size.md, color = LocalColors.current.muted)
    }
    Bar(pct)
}
