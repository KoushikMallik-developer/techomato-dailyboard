package com.techomato.dailyboard.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.techomato.dailyboard.app.authMessage
import com.techomato.dailyboard.theme.LocalColors
import com.techomato.dailyboard.theme.Palettes
import com.techomato.dailyboard.theme.Size
import com.techomato.dailyboard.ui.*
import com.techomato.dailyboard.widgets.board
import com.techomato.dailyboard.widgets.rememberPolled
import com.techomato.dailyboard.widgets.store
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private val Reminders = listOf(
    "habits" to "Habit reminder times", "bills" to "Bills (day before and on the day)", "tasks" to "Task due dates", "notes" to "Note reminders",
    "subs" to "Subscription renewals (day before)", "docs" to "Document expiry dates", "meds" to "Medicine times",
)

@Composable
private fun SettingRow(label: String, content: @Composable RowScope.() -> Unit) =
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(vertical = 4.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        T(label, Modifier.weight(1f))
        content()
    }

/** A risky action in two steps. The second step shows a warning where the first button was, so a double tap cannot confirm it. */
@Composable
private fun Sure(label: String, warning: String, confirm: String, onConfirm: () -> Unit) {
    var ask by remember { mutableStateOf(false) }
    if (!ask) Btn(label, { ask = true }, Modifier.fillMaxWidth(), ghost = true)
    else Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Note(warning, LocalColors.current.bad)
        Btn("Cancel", { ask = false }, Modifier.fillMaxWidth(), ghost = true)
        Btn(confirm, { ask = false; onConfirm() }, Modifier.fillMaxWidth(), danger = true)
    }
}

@Composable
fun SettingsPage() = Screen {
    val s = board
    val store = store
    val c = LocalColors.current
    TopBar()

    Card("Profile") {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            var name by remember { mutableStateOf(s.name) }
            LaunchedEffect(s.name) { if (name.trim() != s.name) name = s.name } // changed on another device
            Input(name, { name = it; store.update { this.name = it.trim() } }, "Your name", "Your name", max = 30)
            T("Currency", size = Size.xs, color = c.muted)
            Chips { listOf("₹" to "Rupee", "$" to "Dollar", "€" to "Euro", "£" to "Pound").forEach { (sign, label) -> Chip(sign, { store.update { cur = sign } }, s.cur == sign, a11y = label) } }
        }
    }

    Card("Color palette") {
        val chosen = if (s.palette in Palettes) s.palette else "orange"
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Palettes.entries.chunked(3).forEach { row ->
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                    row.forEach { (id, p) ->
                        val on = chosen == id
                        val shape = RoundedCornerShape(12.dp)
                        Column(
                            Modifier.weight(1f).press(label = p.name) { store.update { palette = id } }.semantics { selected = on }
                                .clip(shape).background(c.soft).border(if (on) 2.dp else 1.dp, if (on) c.brand else c.line, shape).heightIn(min = 64.dp).padding(8.dp),
                            Arrangement.spacedBy(6.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy((-5).dp)) {
                                listOf(p.light.brand, p.light.panel, p.light.bg).forEach { Box(Modifier.size(18.dp).clip(CircleShape).background(it).border(1.dp, c.line, CircleShape)) }
                            }
                            T(p.name, size = Size.xs, weight = if (on) FontWeight.SemiBold else FontWeight.Normal)
                        }
                    }
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }

    Card("Appearance") { Seg(s.theme, listOf("system" to "System", "light" to "Light", "dark" to "Dark"), { v -> store.update { theme = v } }) }

    Card("Widgets", "on, off, order") {
        fun move(i: Int, by: Int) = store.update {
            val j = i + by
            if (j in order.indices) order[i] = order[j].also { order[j] = order[i] }
        }
        s.order.forEachIndexed { i, k ->
            val title = Widgets[k]?.title ?: return@forEachIndexed
            key(k) {
                SettingRow(title) {
                    if (i > 0) LinkBtn("↑", { move(i, -1) }, a11y = "Move $title up") else Spacer(Modifier.width(10.dp))
                    if (i < s.order.lastIndex) LinkBtn("↓", { move(i, 1) }, a11y = "Move $title down") else Spacer(Modifier.width(10.dp))
                    Toggle(s.on[k] == true, { v -> store.update { on[k] = v } }, "Show $title on Home")
                }
            }
        }
    }

    Card("Reminders", "phone notifications") {
        Reminders.forEach { (k, label) ->
            SettingRow(label) { Toggle(s.notif[k] != false, { v -> store.update { notif[k] = v } }, "Remind me about ${label.lowercase()}") }
        }
        val reminders = store.reminders
        if (reminders != null && !rememberPolled { reminders.exactAllowed() }) {
            Note("Alarms may ring late or not at all while the phone sleeps, because exact alarms are not allowed.", LocalColors.current.bad)
            Btn("Allow exact alarms", { reminders.askExact() }, Modifier.fillMaxWidth())
        }
        Note("Alarms, event alerts and yearly dates have their own switches. Reminders go out at 09:00; the phone must allow notifications.")
    }

    UpdateCard()
    AccountCard()
}

@Composable
private fun AccountCard() {
    val store = store
    val c = LocalColors.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val session = store.auth.session
    fun run(work: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = ""
        scope.launch {
            try { work() } catch (e: CancellationException) { throw e } catch (e: Exception) { error = authMessage(e) } finally { busy = false }
        }
    }
    Card("Account and data") {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (store.auth.on) {
                T(session?.email?.ifEmpty { null } ?: "Signed in")
                if (store.sync.isNotEmpty()) Note(store.sync)
                if (error.isNotEmpty()) Note(error, c.bad)
                Note("Your data is stored on this device and kept in step with your account on every device where you sign in.")
                Btn(if (busy) "Please wait" else "Sign out", { run { store.signOut() } }, Modifier.fillMaxWidth(), ghost = true)
                Sure("Delete account", "This deletes your account and all its data on every device. It cannot be undone.", "Delete my account for good") { run { store.deleteAccount() } }
            } else Note("Your data is stored on this device. Sign in is off because this build has no Firebase keys; add them to .env and rebuild.")
            Box(Modifier.fillMaxWidth().height(1.dp).background(c.line))
            if (session != null) Note("Erasing also removes the data from your other devices. A copy stays on this device.")
            Sure("Erase all data", "This erases your whole board" + (if (session != null) " on all your devices" else "") + ". It cannot be undone.", "Erase all my data") { store.reset() }
        }
    }
}
