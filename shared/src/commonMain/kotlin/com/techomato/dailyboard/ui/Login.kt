package com.techomato.dailyboard.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalUriHandler
import com.techomato.dailyboard.app.AppStore
import com.techomato.dailyboard.app.Config
import com.techomato.dailyboard.app.authMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.platform.LocalAutofillManager
import androidx.compose.ui.semantics.contentType
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.techomato.dailyboard.theme.LocalColors
import com.techomato.dailyboard.theme.Size

@Composable
private fun Field(title: String, action: @Composable () -> Unit = {}, input: @Composable () -> Unit) =
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            T(title, size = Size.xs, weight = FontWeight.Medium, color = LocalColors.current.muted)
            action()
        }
        input()
    }

/** The sign-in wall: shown instead of the app until someone is signed in. One screen with a Sign in / Create account switch. */
@Composable
fun Login(store: AppStore) {
    var create by rememberSaveable { mutableStateOf(false) }
    var email by rememberSaveable { mutableStateOf("") }
    var pw by rememberSaveable { mutableStateOf("") }
    var pw2 by rememberSaveable { mutableStateOf("") }
    var show by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf<Pair<String, Boolean>?>(null) } // text, ok
    val scope = rememberCoroutineScope()
    val uri = LocalUriHandler.current
    val autofill = LocalAutofillManager.current
    fun run(ok: String? = null, block: suspend () -> Unit) {
        if (busy) return
        busy = true
        msg = null
        scope.launch {
            try { block(); ok?.let { msg = it to true } }
            catch (e: Exception) { if (e is CancellationException) throw e; msg = authMessage(e) to false }
            finally { busy = false }
        }
    }
    val submit = {
        when {
            email.isBlank() || pw.isEmpty() -> msg = "Enter your email and password." to false
            create && pw != pw2 -> msg = "The two passwords do not match." to false
            else -> run {
                if (create) store.auth.signUp(email, pw) else store.auth.signIn(email, pw)
                autofill?.commit() // the password manager offers to save only what worked
            }
        }
    }
    AuthShell(below = "Your board is stored on this device and backed up to your account.") {
        Seg(create, listOf(false to "Sign in", true to "Create account"), { create = it; msg = null; pw2 = "" })
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Field("Email") {
                Input(email, { email = it }, "you@example.com", "Email", Modifier.semantics { contentType = ContentType.EmailAddress }, keyboard = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next, autoCorrectEnabled = false))
            }
            Field("Password", { LinkBtn(if (show) "Hide" else "Show", { show = !show }) }) {
                Input(
                    pw, { pw = it }, if (create) "At least 6 characters" else "Your password", "Password", secret = !show,
                    modifier = Modifier.semantics { contentType = if (create) ContentType.NewPassword else ContentType.Password },
                    keyboard = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = if (create) ImeAction.Next else ImeAction.Go),
                    actions = KeyboardActions(onGo = { submit() }),
                )
            }
            if (create) Field("Confirm password") {
                Input(pw2, { pw2 = it }, "Type it again", "Confirm password", Modifier.semantics { contentType = ContentType.NewPassword }, secret = !show, keyboard = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Go), actions = KeyboardActions(onGo = { submit() }))
            }
        }
        msg?.let { (text, ok) -> T(text, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, size = Size.xs, color = if (ok) LocalColors.current.ok else LocalColors.current.bad) }
        Btn(if (busy) "Please wait" else if (create) "Create account" else "Sign in", submit, Modifier.fillMaxWidth())
        if (store.google != null) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Box(Modifier.weight(1f).height(1.dp).background(LocalColors.current.line))
                T("or", size = Size.xs, color = LocalColors.current.muted)
                Box(Modifier.weight(1f).height(1.dp).background(LocalColors.current.line))
            }
            Btn("Continue with Google", { run { store.auth.signInGoogle() } }, Modifier.fillMaxWidth(), ghost = true)
        }
        if (!create) Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            LinkBtn("Forgot password?", { if (email.isBlank()) msg = "Type your email above first." to false else run("Check your email for a reset link.") { store.auth.sendReset(email) } })
        }
        if (Config.PRIVACY_URL.isNotEmpty()) Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            LinkBtn("Privacy policy", { runCatching { uri.openUri(Config.PRIVACY_URL) } })
        }
    }
}
