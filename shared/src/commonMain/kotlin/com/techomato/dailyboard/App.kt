package com.techomato.dailyboard

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.font.FontWeight
import com.techomato.dailyboard.app.AppStore
import com.techomato.dailyboard.app.LocalStore
import com.techomato.dailyboard.app.LocalUi
import com.techomato.dailyboard.app.UiState
import com.techomato.dailyboard.screens.*
import com.techomato.dailyboard.theme.DailyBoardTheme
import com.techomato.dailyboard.theme.Layout
import com.techomato.dailyboard.theme.LocalColors
import com.techomato.dailyboard.theme.LocalLayout
import com.techomato.dailyboard.theme.Size
import com.techomato.dailyboard.ui.*

@Composable
fun App(store: AppStore, ui: UiState = remember { UiState() }) {
    val state = store.state
    DailyBoardTheme(state?.palette ?: "orange", state?.theme ?: "dark") {
        BoxWithConstraints(Modifier.fillMaxSize().background(LocalColors.current.bg)) {
            CompositionLocalProvider(LocalStore provides store, LocalUi provides ui, LocalLayout provides Layout(maxWidth)) {
                val session = store.auth.session
                val signedOut = store.auth.on && (session == null || !session.verified)
                LaunchedEffect(signedOut) { if (signedOut) { ui.closeSheet(); ui.ring.clear(); ui.home() } } // the next account starts on Home, with nothing of this one
                LaunchedEffect(state) { ui.refreshDay() }
                when {
                    state == null -> {}
                    // never open the board without a login wall outside a developer build
                    !store.auth.on && !store.debug -> AuthShell(content = {
                        T("Setup missing", size = Size.xl, weight = FontWeight.Bold)
                        T("This build has no Firebase keys, so sign-in is not possible. Add DAILYBOARD_FIREBASE_API_KEY to the build and rebuild.", color = LocalColors.current.muted)
                    })
                    store.auth.on && session == null -> Login(store)
                    store.auth.on && session?.verified == false -> VerifyEmail(store)
                    else -> Shell(
                        tabPage = { tab ->
                            when (tab) {
                                1 -> AppsPage()
                                2 -> InsightsPage()
                                3 -> SettingsPage()
                                else -> HomePage()
                            }
                        },
                        overPage = { page -> if (page == "search") SearchPage() else WidgetPage(page) },
                    )
                }
                if (store.problem.isNotEmpty()) Box(
                    Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(12.dp).clip(RoundedCornerShape(12.dp)).background(LocalColors.current.card)
                        .border(2.dp, LocalColors.current.bad, RoundedCornerShape(12.dp)).clickable { store.problem = "" }
                        .semantics { liveRegion = LiveRegionMode.Assertive }.padding(14.dp),
                ) { T(store.problem + " Tap to hide.", size = Size.md, color = LocalColors.current.bad) }
                if (!ui.splashDone) Splash(ready = state != null, calm = store.calm) { ui.splashDone = true }
            }
        }
    }
}
