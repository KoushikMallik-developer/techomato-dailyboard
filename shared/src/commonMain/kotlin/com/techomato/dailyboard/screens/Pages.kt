// Home, the widget list, search and the single-widget page.
package com.techomato.dailyboard.screens

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.techomato.dailyboard.data.*
import com.techomato.dailyboard.theme.LocalColors
import com.techomato.dailyboard.theme.LocalLayout
import com.techomato.dailyboard.theme.Size
import com.techomato.dailyboard.ui.*
import com.techomato.dailyboard.widgets.*

@Composable
private fun WidgetCard(key: String) {
    when (key) {
        "habits" -> HabitsCard()
        "personal" -> TasksCard("personal", "Personal tasks")
        "office" -> TasksCard("office", "Office tasks")
        "calendar" -> CalendarCard()
        "alarms" -> AlarmsCard()
        "dates" -> DatesCard()
        "spend" -> SpendCard()
        "goals" -> GoalsCard()
        "learn" -> LearnCard()
        "proj" -> ProjCard()
        "health" -> HealthCard()
        "journal" -> JournalCard()
        "notes" -> NotesCard()
        "watch" -> WatchCard()
        "bills" -> BillsCard()
        "subs" -> SubsCard()
        "docs" -> DocsCard()
        "trips" -> TripsCard()
        "meds" -> MedsCard()
        "shop" -> ShopCard()
    }
}

@Composable
private fun WidgetBody(key: String) {
    when (key) {
        "habits" -> HabitsPage()
        "personal", "office" -> TasksPage(key)
        "calendar" -> CalendarPage()
        "alarms" -> AlarmsPage()
        "dates" -> DatesPage()
        "spend" -> SpendPage()
        "goals" -> GoalsPage()
        "learn" -> LearnPage()
        "proj" -> ProjPage()
        "health" -> HealthPage()
        "journal" -> JournalPage()
        "notes" -> NotesPage()
        "watch" -> WatchPage()
        "bills" -> BillsPage()
        "subs" -> SubsPage()
        "docs" -> DocsPage()
        "trips" -> TripsPage()
        "meds" -> MedsPage()
        "shop" -> ShopPage()
    }
}

@Composable
fun HomePage() = Screen(wide = true) {
    val s = board
    val ui = ui
    val cols = LocalLayout.current.homeCols
    val shown = s.order.mapNotNull { k -> Widgets[k]?.takeIf { s.on[k] == true } }
    TopBar()
    UpdateNotice()
    Hero()
    Agenda()
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
        repeat(cols) { col ->
            Column(Modifier.weight(1f), Arrangement.spacedBy(12.dp)) {
                shown.filterIndexed { i, _ -> i % cols == col }.forEach { w ->
                    key(w.key) { CompositionLocalProvider(LocalCardLink provides CardLink(w.icon) { ui.open(w.key) }) { WidgetCard(w.key) } }
                }
            }
        }
    }
    if (shown.isEmpty()) Card { T("No widgets on Home. Turn some on in Settings.", color = LocalColors.current.muted) }
    Box(Modifier.fillMaxWidth(), Alignment.Center) { LinkBtn("See all widgets", { ui.tab = 1 }) }
}

@Composable
fun AppsPage() = Screen(wide = true) {
    val s = board
    val ui = ui
    val c = LocalColors.current
    rememberNow() // the live lines under each tile follow the clock
    val cols = LocalLayout.current.tileCols
    TopBar()
    s.order.filter { it in Widgets }.chunked(cols).forEach { row ->
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), Arrangement.spacedBy(12.dp)) {
            row.forEach { k ->
                val w = Widgets.getValue(k)
                val live = s.liveStat(k)
                val off = s.on[k] != true
                Column(
                    Modifier.weight(1f).fillMaxHeight()
                        .press(label = "${w.title}, $live" + if (off) ", not on Home" else "") { ui.open(k) }
                        .box(c.card, c.line, 16.dp).heightIn(min = 148.dp).padding(16.dp),
                    Arrangement.spacedBy(12.dp),
                ) {
                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.Top) { // a label rather than a faded tile, which would also fade the text
                        IconTile(w.icon)
                        if (off) Tag("Not on Home")
                    }
                    Column {
                        T(w.title, size = Size.md, weight = FontWeight.SemiBold)
                        T(live, size = Size.xs, color = c.muted)
                        T(w.blurb, size = Size.xs, color = c.muted)
                    }
                }
            }
            repeat(cols - row.size) { Spacer(Modifier.weight(1f)) } // a lone last tile keeps the size of the others
        }
    }
}

@Composable
fun SearchPage() = Screen {
    val s = board
    val ui = ui
    val c = LocalColors.current
    var q by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val found = s.searchResults(q)
    TopBar()
    PageHead("Search", back = ui::back)
    Input(q, { q = it }, "Search everything", "Search everything", Modifier.focusRequester(focus))
    Card {
        if (found == null) Empty("Type at least two letters.")
        else if (found.isEmpty()) Empty("No matches.")
        else found.forEach { r ->
            Row(
                Modifier.fillMaxWidth().divider(c.line).press { ui.open(r.k) }.heightIn(min = 48.dp).padding(vertical = 10.dp),
                Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
            ) {
                Widgets[r.k]?.let { Icon(it.icon, 20.dp, c.brand) }
                Column(Modifier.weight(1f)) {
                    T(r.title.take(90), weight = FontWeight.Medium, lines = 2)
                    T(r.sub, size = Size.xs, color = c.muted)
                }
            }
        }
    }
}

@Composable
fun WidgetPage(key: String) = Screen {
    val store = store
    val ui = ui
    val w = Widgets[key]
    TopBar()
    if (w == null) {
        PageHead("Not found", back = ui::back)
        T("Unknown widget.")
        return@Screen
    }
    fun add(type: String, ctx: String) {
        if (type != "note") return ui.openSheet(type, ctx)
        var id = 0L
        store.update { id = newNote(ui.nfolder).id }
        ui.nview = "edit"
        ui.nid = id
    }
    PageHead(w.title, back = ui::back, action = w.add?.let { (type, ctx) -> "+ Add" to { add(type, ctx) } })
    WidgetBody(key)
}
