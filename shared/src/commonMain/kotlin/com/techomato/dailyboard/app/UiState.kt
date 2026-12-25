// Screen state that is not saved: where you are, which sheet is open, the selected day, open note or project, ringing alarms.
package com.techomato.dailyboard.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import com.techomato.dailyboard.data.RingItem
import com.techomato.dailyboard.data.today
import com.techomato.dailyboard.data.todayKey
import com.techomato.dailyboard.data.monthNo

data class SheetReq(val type: String, val ctx: String = "", val id: String = "")

class UiState {
    /** The opening animation has played; it runs once per launch, not on every rotation. */
    var splashDone by mutableStateOf(false)
    var sheet by mutableStateOf<SheetReq?>(null)
    var day by mutableStateOf(todayKey())
    var calYear by mutableStateOf(today().year)
    var calMonth by mutableStateOf(today().monthNo) // 1..12
    var cview by mutableStateOf("day") // day, week, month, agenda
    var slot by mutableStateOf("")
    var nview by mutableStateOf("folders") // folders, list, edit
    var nfolder by mutableStateOf("All")
    var nid by mutableStateOf(0L)
    var pview by mutableStateOf("list") // list, detail
    var pid by mutableStateOf(0L)
    val ring = mutableStateListOf<RingItem>()

    var tab by mutableStateOf(0) // 0 home, 1 widgets, 2 insights, 3 settings
    /** Pages opened over the tabs: a widget key or "search". */
    val pages = mutableStateListOf<String>()
    fun open(page: String) { if (pages.lastOrNull() != page) pages.add(page) }
    fun back() { pages.removeLastOrNull() }
    fun home() { pages.clear(); tab = 0 }

    /** How many times Back can be pressed before the app is at Home with nothing open. */
    val depth get() = ring.size + (if (sheet != null) 1 else 0) + pages.size + (if (tab != 0) 1 else 0)
    /** What the Back button does: the topmost thing goes first. */
    fun stepBack() {
        if (ring.isNotEmpty()) ring.removeAt(0) else if (sheet != null) dismissSheet() else if (pages.isNotEmpty()) back() else tab = 0
    }

    fun openSheet(type: String, ctx: String = "", id: Any = "") { sheet = SheetReq(type, ctx, id.toString()); unsaved = false; asking = false }
    fun closeSheet() { sheet = null; slot = ""; unsaved = false; asking = false }

    /** The open form holds typed text that is not saved yet, and the sheet is asking whether to throw it away. */
    var unsaved by mutableStateOf(false)
    var asking by mutableStateOf(false)
    /** Closing by a tap outside or Back: with unsaved text, ask first. The Cancel link closes at once. */
    fun dismissSheet() { if (unsaved) asking = true else closeSheet() }

    private var lastDay = todayKey()
    /** After midnight or a long time away, jump back to today. */
    fun refreshDay() {
        if (todayKey() == lastDay) return
        lastDay = todayKey()
        day = lastDay; calYear = today().year; calMonth = today().monthNo
    }
}

val LocalStore = staticCompositionLocalOf<AppStore> { error("no store") }
val LocalUi = staticCompositionLocalOf<UiState> { error("no ui state") }
