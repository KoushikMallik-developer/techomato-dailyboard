package com.techomato.dailyboard.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.techomato.dailyboard.app.LocalStore
import com.techomato.dailyboard.app.LocalUi
import com.techomato.dailyboard.data.*
import com.techomato.dailyboard.theme.LocalColors
import com.techomato.dailyboard.theme.Size
import kotlinx.coroutines.delay

/** Rings alarms and calendar event alerts while the app is open, on a full-screen card. */
@Composable
fun RingHost() {
    val store = LocalStore.current
    val ui = LocalUi.current
    val c = LocalColors.current
    val reminders = store.reminders

    LaunchedEffect(Unit) {
        while (true) {
            val now = nowMillis()
            store.state?.ringing(now)?.let { r ->
                store.update { rang(r, now) }
                ui.ring.addAll(r.items)
            }
            delay(1000)
        }
    }
    LaunchedEffect(Unit) { delay(3000); reminders?.allow(again = false) }

    val r = ui.ring.firstOrNull() ?: return
    DisposableEffect(r) {
        reminders?.vibrate(true)
        onDispose { reminders?.vibrate(false) }
    }
    fun next() { reminders?.silence(); ui.ring.removeFirstOrNull() }

    // a tap outside must not dismiss an alarm
    Dialog(::next, DialogProperties(dismissOnClickOutside = false, usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color(0xBF0A111E)).padding(16.dp), Alignment.Center) {
            Column(
                Modifier.widthIn(max = 360.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(c.card)
                    .semantics { liveRegion = LiveRegionMode.Assertive }.padding(start = 16.dp, end = 16.dp, top = 22.dp, bottom = 18.dp),
                Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally,
            ) {
                T(if (r.kind == "alarm") "Alarm" else "Calendar event", color = c.muted)
                T(r.time, size = 56.sp, weight = FontWeight.Bold, tight = true)
                T(r.title, size = Size.xl, weight = FontWeight.SemiBold, align = TextAlign.Center)
                val pre = r.pre
                val sub = if (r.snoozed != null) "Snoozed reminder" else if (r.kind == "event") (if (pre != null && pre > 0) "Starts in $pre min" else "Starting now") else ""
                T(sub + if (ui.ring.size > 1) " · +${ui.ring.size - 1} more" else "", size = Size.xs, color = c.muted)
                val snooze = if (r.snooze > 0) r.snooze else 5
                Btn("Dismiss", ::next, Modifier.fillMaxWidth())
                Btn("Snooze $snooze min", {
                    store.update { snz.add(Snooze(nowMillis() + snooze * 60_000L, r.copy(snoozed = 1))) }
                    next()
                }, Modifier.fillMaxWidth(), ghost = true)
            }
        }
    }
}
