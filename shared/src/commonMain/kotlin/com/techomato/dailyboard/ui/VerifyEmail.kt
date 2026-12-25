package com.techomato.dailyboard.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.techomato.dailyboard.app.AppStore
import com.techomato.dailyboard.app.authMessage
import com.techomato.dailyboard.theme.LocalColors
import com.techomato.dailyboard.theme.Size
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Shown after sign-up until the link in the email has been opened. */
@Composable
fun VerifyEmail(store: AppStore) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf<Pair<String, Boolean>?>(null) } // text, ok
    fun run(block: suspend () -> Unit) = scope.launch {
        try { block() } catch (e: Exception) { if (e is CancellationException) throw e; msg = authMessage(e) to false }
    }
    // on opening, and on coming back from the mail app: ask Firebase again, because a saved sign-in can still say "not verified"
    val focused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(focused) { if (focused) runCatching { store.auth.checkVerified() } }
    AuthShell(below = "Wrong address? Sign out and create the account again with the right one.") {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            T("Check your email", size = Size.xl, weight = FontWeight.Bold)
            T("We sent a link to ${store.auth.session?.email ?: "your email"}. Open it to confirm that this address is yours, then come back here.", color = LocalColors.current.muted)
        }
        msg?.let { (text, ok) -> T(text, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, size = Size.xs, color = if (ok) LocalColors.current.ok else LocalColors.current.bad) }
        Btn(if (busy) "Please wait" else "I have verified", {
            if (!busy) run {
                busy = true
                try { if (!store.auth.checkVerified()) msg = "Not verified yet. Open the link in the email, then tap again." to false }
                finally { busy = false }
            }
        }, Modifier.fillMaxWidth())
        Btn("Resend email", { msg = null; run { store.auth.sendVerification(); msg = "Sent again. Check your inbox and spam folder." to true } }, Modifier.fillMaxWidth(), ghost = true)
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            LinkBtn("Sign out", { scope.launch { store.signOut() } })
        }
    }
}
