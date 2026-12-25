// The frame around the signed-in app: top bar, tab bar with the quick-add button, and which page shows.
package com.techomato.dailyboard.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.techomato.dailyboard.app.LocalUi
import com.techomato.dailyboard.theme.LocalColors
import com.techomato.dailyboard.theme.LocalLayout
import com.techomato.dailyboard.theme.Size

private val Tabs = listOf("home-outline" to "Home", "grid-outline" to "Widgets", "bar-chart-outline" to "Insights", "options-outline" to "Settings")

/** Logo and app name. Quick add lives in the tab bar. */
@Composable
fun TopBar() = Row(Modifier.padding(top = 2.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
    Logo(22.dp)
    T("DailyBoard", weight = FontWeight.Bold, tight = true)
}

/** Home, Widgets, a raised quick-add button, Insights, Settings. */
@Composable
private fun TabBar() {
    val ui = LocalUi.current
    val c = LocalColors.current
    Column(Modifier.fillMaxWidth().background(c.card)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(c.line))
        Row(
            Modifier.align(Alignment.CenterHorizontally).navigationBarsPadding().padding(horizontal = 8.dp).widthIn(max = LocalLayout.current.maxW).fillMaxWidth().selectableGroup(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            @Composable
            fun RowScope.item(i: Int) {
                val (icon, label) = Tabs[i]
                val on = ui.tab == i
                Column(
                    Modifier.weight(1f).press(0.92f, role = Role.Tab) { ui.tab = i }.semantics { selected = on }.heightIn(min = 44.dp).padding(top = 10.dp, bottom = 8.dp),
                    Arrangement.spacedBy(2.dp), Alignment.CenterHorizontally,
                ) {
                    Icon(icon, 22.dp, if (on) c.brandDeep else c.muted)
                    T(label, size = Size.xs, weight = if (on) FontWeight.SemiBold else FontWeight.Medium, color = if (on) c.brandDeep else c.muted)
                }
            }
            item(0); item(1)
            val shape = RoundedCornerShape(16.dp)
            Box(
                Modifier.offset(y = (-9).dp).padding(horizontal = 6.dp).press(0.9f, label = "Quick add") { ui.openSheet("menu") }
                    .shadow(6.dp, shape).size(52.dp).clip(shape).background(c.brand),
                Alignment.Center,
            ) { Icon("add", 28.dp, c.brandInk) }
            item(2); item(3)
        }
    }
}

/** The signed-in app. Pages opened over the tabs hide the tab bar, as a stack screen does. */
@Composable
fun Shell(tabPage: @Composable (Int) -> Unit, overPage: @Composable (String) -> Unit) {
    val ui = LocalUi.current
    val c = LocalColors.current
    val page = ui.pages.lastOrNull()
    val kept = rememberSaveableStateHolder() // each tab keeps its scroll position
    Column(Modifier.fillMaxSize().background(c.bg).imePadding()) { // pages shrink above the keyboard
        Box(Modifier.weight(1f).statusBarsPadding().then(if (page != null) Modifier.navigationBarsPadding() else Modifier)) {
            if (page == null) kept.SaveableStateProvider(ui.tab) { tabPage(ui.tab) } else key(page) { overPage(page) }
        }
        if (page == null) TabBar()
    }
    SheetHost()
    RingHost()
}
