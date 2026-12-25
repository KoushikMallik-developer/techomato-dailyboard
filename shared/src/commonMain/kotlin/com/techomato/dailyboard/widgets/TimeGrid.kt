package com.techomato.dailyboard.widgets

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.techomato.dailyboard.data.*
import com.techomato.dailyboard.theme.LocalColors
import com.techomato.dailyboard.theme.Size
import com.techomato.dailyboard.ui.*

private val Gutter = 40.dp
private fun hh(h: Int) = pad(h) + ":00"
private fun clock(m: Int) = pad(m / 60 % 24) + ":" + pad(m % 60)

/** An hour-by-hour grid for one day or a week. Shows 07:00 to 20:00, wider when events fall outside that. */
@Composable
fun TimeGrid(
    days: List<String>, byDay: Map<String, List<CalEvent>>, onSlot: (day: String, time: String) -> Unit, onEvent: (Long) -> Unit,
    onDay: (String) -> Unit, selected: String, faded: (CalEvent) -> Boolean,
) {
    val c = LocalColors.current
    val now = rememberNow()
    val today = now.date.key()
    val week = days.size > 1
    val hr = if (week) 46.dp else 56.dp
    val blocks = days.map { layout(byDay[it].orEmpty()) }
    val all = blocks.flatten()
    val from = minOf(7, all.minOfOrNull { it.start / 60 } ?: 7)
    val to = minOf(23, maxOf(20, all.maxOfOrNull { (it.end - 1) / 60 } ?: 20))
    val height = hr * (to - from + 1)
    val nowMin = now.hour * 60 + now.minute
    fun color(cat: String) = if (cat == "Office") c.ok else if (cat == "Other") c.warn else c.brand
    Column(Modifier.fillMaxWidth()) {
        if (week) Row(Modifier.fillMaxWidth().padding(start = Gutter, bottom = 6.dp)) {
            days.forEach { d ->
                val date = fromKey(d)
                val on = d == selected
                val isToday = d == today
                Column(
                    Modifier.weight(1f).press(label = date.said("EEEEdMMMM", "${date.weekdayName} ${date.day} ${date.monthName}")) { onDay(d) },
                    Arrangement.spacedBy(2.dp), Alignment.CenterHorizontally,
                ) {
                    T(date.weekdayName.take(1), size = Size.xs, color = c.muted)
                    Box(
                        Modifier.size(28.dp).clip(CircleShape).background(if (on) c.brand else Color.Transparent).border(1.5.dp, if (isToday && !on) c.brand else Color.Transparent, CircleShape),
                        Alignment.Center,
                    ) { T("${date.day}", size = Size.md, weight = if (isToday) FontWeight.Bold else FontWeight.Medium, color = if (on) c.brandInk else if (isToday) c.brandDeep else c.ink) }
                }
            }
        }
        Row(Modifier.fillMaxWidth().height(height)) {
            Box(Modifier.width(Gutter).fillMaxHeight()) {
                for (h in from..to) T(hh(h), Modifier.align(Alignment.TopEnd).offset(y = hr * (h - from) - 7.dp).padding(end = 6.dp), size = Size.xs, color = c.muted)
            }
            days.forEachIndexed { di, d ->
                BoxWithConstraints(Modifier.weight(1f).fillMaxHeight().background(if (d == selected && week) c.soft else Color.Transparent)) {
                    val width = maxWidth
                    Box(Modifier.width(1.dp).fillMaxHeight().background(c.line))
                    for (h in from..to) Column(
                        Modifier.fillMaxWidth().height(hr).offset(y = hr * (h - from))
                            .focusRing().clickable { onSlot(d, hh(h)) }.semantics { contentDescription = "Add event on $d at ${hh(h)}" },
                    ) { Box(Modifier.fillMaxWidth().height(1.dp).background(c.line)) }
                    blocks[di].forEach { b ->
                        val col = color(b.e.cat)
                        val tall = maxOf(22.dp, hr * ((b.end - b.start) / 60f) - 2.dp)
                        Box(
                            Modifier.offset(x = width * (b.lane.toFloat() / b.n), y = hr * ((b.start - from * 60) / 60f))
                                .width(width / b.n).height(tall).padding(horizontal = 1.dp)
                                .press(label = "${b.e.t}, ${b.e.cat}, ${clock(b.start)} to ${clock(b.end)}") { onEvent(b.e.id) },
                        ) {
                            Row(Modifier.fillMaxSize().alpha(if (faded(b.e)) 0.45f else 1f).clip(RoundedCornerShape(6.dp)).background(col.copy(alpha = 0.15f))) {
                                Box(Modifier.width(3.dp).fillMaxHeight().background(col))
                                Column(Modifier.padding(horizontal = 5.dp, vertical = 2.dp)) {
                                    T(b.e.t, size = Size.xs, weight = FontWeight.SemiBold, lines = if (week) 2 else 1)
                                    if (!week && b.e.tid == null && tall >= 36.dp) T("${clock(b.start)} to ${clock(b.end)}", size = Size.xs, color = c.muted, lines = 1)
                                }
                            }
                        }
                    }
                    if (d == today && nowMin >= from * 60 && nowMin <= (to + 1) * 60) Box(Modifier.fillMaxWidth().height(2.dp).offset(y = hr * ((nowMin - from * 60) / 60f)).background(c.bad)) {
                        Box(Modifier.offset((-4).dp, (-3).dp).requiredSize(8.dp).clip(CircleShape).background(c.bad))
                    }
                }
            }
        }
        // the colour of a block is its type: say which is which
        Row(Modifier.padding(top = 8.dp), Arrangement.spacedBy(12.dp)) {
            listOf("Personal", "Office", "Other").forEach { cat ->
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(color(cat)))
                    T(cat, size = Size.xs, color = c.muted)
                }
            }
        }
    }
}
