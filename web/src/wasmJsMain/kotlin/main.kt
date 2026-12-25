@file:OptIn(ExperimentalWasmJsInterop::class)

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeViewport
import com.techomato.dailyboard.App
import com.techomato.dailyboard.app.AppStore
import com.techomato.dailyboard.app.BackStack
import com.techomato.dailyboard.app.UiState
import com.techomato.dailyboard.data.DeviceFormat
import com.techomato.dailyboard.data.monthNo
import kotlinx.coroutines.MainScope

private fun historyDepth(): Int = js("(history.state && history.state.depth) | 0")
private fun pushDepth(depth: Int): Unit = js("history.pushState({ depth: depth }, '')")
private fun travel(by: Int): Unit = js("history.go(by)")
private fun onPop(f: (Int) -> Unit): Unit = js("window.addEventListener('popstate', (e) => f((e.state && e.state.depth) | 0))")
private fun hideBoot(): Unit = js("document.getElementById('boot')?.remove()")

// shortcut: the bundled font has only Latin letters and the app is in English, so other languages read as British English.
private fun jsDate(y: Int, m: Int, d: Int, skeleton: String): String = js(
    """{
        const n = (c) => skeleton.split(c).length - 1, o = {};
        if (n("E")) o.weekday = n("E") === 4 ? "long" : "short";
        if (n("M")) o.month = n("M") === 4 ? "long" : "short";
        if (n("d")) o.day = "numeric";
        if (n("y")) o.year = "numeric";
        return new Date(y, m - 1, d, 12).toLocaleDateString(navigator.language.startsWith("en") ? navigator.language : "en-GB", o);
    }""",
)
private fun jsTime(h: Int, m: Int): String = js(
    """new Date(2000, 0, 1, h, m).toLocaleTimeString(navigator.language.startsWith("en") ? navigator.language : "en-GB", { hour: "2-digit", minute: "2-digit" }).replace("\u202f", " ")""",
)

@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    DeviceFormat.date = { d, skeleton -> jsDate(d.year, d.monthNo, d.day, skeleton) }
    DeviceFormat.time = ::jsTime
    val store = AppStore(WebPlatform(), MainScope())
    val ui = UiState()
    val history = BackStack(historyDepth(), ::pushDepth, ::travel)
    // a step that only asks ("throw away what you typed?") leaves the app as deep as before: put back the history entry that Back used up
    onPop { depth -> repeat(history.popped(depth)) { ui.stepBack() }; history.show(ui.depth) }
    ComposeViewport {
        LaunchedEffect(Unit) { withFrameNanos { }; hideBoot() } // the page's own "Loading" stays until the first frame is drawn
        LaunchedEffect(Unit) { snapshotFlow { ui.depth }.collect(history::show) }
        App(store, ui)
    }
}
