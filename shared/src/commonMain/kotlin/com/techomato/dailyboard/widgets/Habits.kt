package com.techomato.dailyboard.widgets

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.techomato.dailyboard.app.AppStore
import com.techomato.dailyboard.data.*
import com.techomato.dailyboard.theme.LocalColors
import com.techomato.dailyboard.theme.Size
import com.techomato.dailyboard.ui.*

fun AppStore.toggleHabit(id: Long, day: String) = update { habits.find { it.id == id }?.let { if (day in it.done) it.done.remove(day) else it.done[day] = 1 } }

private fun said(name: String, k: String, done: Boolean) = "$name, ${dayLabel(k)}, ${if (done) "done" else "not done"}"

@Composable
fun HabitsCard() {
    val s = board
    val store = store
    val c = LocalColors.current
    val t = todayKey()
    Card("Habits", "${s.habits.count { t in it.done }}/${s.habits.size} today") {
        if (s.habits.isEmpty()) Empty("No habits yet.")
        s.habits.forEach { h ->
            Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                T(h.n, weight = FontWeight.Medium)
                T("${streaks(h.done).cur}-day streak", size = Size.xs, color = c.muted)
                // seven days across the card, each a full-width 44 dp cell, so a tap lands on the day it was meant for
                Row(Modifier.fillMaxWidth()) {
                    for (j in 6 downTo 0) {
                        val k = ago(j)
                        val on = k in h.done
                        Box(
                            Modifier.weight(1f).heightIn(min = 44.dp).focusRing().toggleable(on, role = Role.Checkbox) { store.toggleHabit(h.id, k) }
                                .semantics { contentDescription = said(h.n, k, on) },
                            Alignment.Center,
                        ) {
                            Box(
                                Modifier.size(22.dp).clip(CircleShape).background(if (on) c.brand else Color.Transparent)
                                    .border(if (j == 0) 2.dp else 1.5.dp, if (on) c.brand else if (j == 0) c.ink else c.muted, CircleShape),
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 12 weeks, Monday to Sunday, one column per week, opening at the latest one. */
@Composable
private fun Heat(h: Habit) {
    val store = store
    val c = LocalColors.current
    val cells = MutableList<String?>(fromKey(ago(83)).dayOfWeek.ordinal) { null }
    for (j in 83 downTo 0) cells.add(ago(j))
    while (cells.size % 7 != 0) cells.add(null)
    val today = todayKey()
    val scroll = rememberScrollState()
    var placed by remember { mutableStateOf(false) }
    LaunchedEffect(scroll.maxValue) { if (!placed && scroll.maxValue > 0 && scroll.maxValue < Int.MAX_VALUE) { placed = true; scroll.scrollTo(scroll.maxValue) } }
    Row(Modifier.fillMaxWidth().horizontalScroll(scroll).semantics { contentDescription = "Last 12 weeks, Monday to Sunday" }, Arrangement.spacedBy(3.dp)) {
        cells.chunked(7).forEach { week ->
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                week.forEach { k ->
                    if (k == null) Spacer(Modifier.size(28.dp)) else {
                        val on = k in h.done
                        val shape = RoundedCornerShape(6.dp)
                        Box(
                            Modifier.size(28.dp).clip(shape).background(if (on) c.brand else c.soft)
                                .then(if (k == today) Modifier.border(2.dp, c.ink, shape) else Modifier)
                                .focusRing().toggleable(on, role = Role.Checkbox) { store.toggleHabit(h.id, k) }
                                .semantics { contentDescription = said(h.n, k, on) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun HabitsPage() {
    val s = board
    val ui = ui
    val c = LocalColors.current
    val t = todayKey()
    val st = s.habits.map { streaks(it.done) }
    val avg = if (st.isEmpty()) 0 else kotlin.math.round(st.sumOf { it.rate }.toDouble() / st.size).toInt()
    Stats(listOf("${s.habits.count { t in it.done }}/${s.habits.size}" to "Done today", "${st.maxOfOrNull { it.cur } ?: 0}" to "Longest streak", "$avg%" to "30-day rate"))
    if (s.habits.isEmpty()) Card { Empty("No habits yet. Tap Add.") }
    s.habits.forEachIndexed { i, h ->
        key(h.id) {
            Card {
                Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f)) {
                        T(h.n, weight = FontWeight.SemiBold)
                        T("Streak ${st[i].cur} · Best ${st[i].best} · 30-day ${st[i].rate}%" + if (h.rt.isNotEmpty()) " · Reminder ${h.rt}" else "", size = Size.xs, color = c.muted)
                    }
                    LinkBtn("Edit", { ui.openSheet("habit", id = h.id) })
                }
                Heat(h)
                Box(Modifier.padding(top = 8.dp)) { Note("Last 12 weeks. Tap a square to fix a past day.") }
            }
        }
    }
}
