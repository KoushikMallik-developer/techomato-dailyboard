import com.techomato.dailyboard.app.BackStack
import com.techomato.dailyboard.app.UiState
import kotlin.test.Test
import kotlin.test.assertEquals

class BackStackTest {
    private val calls = mutableListOf<String>()
    private fun stack(start: Int = 0) = BackStack(start, { calls.add("push $it") }, { calls.add("go $it") })

    @Test fun backButtonStepsTheAppAndClosingInTheAppRewindsHistory() {
        val s = stack()
        s.show(2)
        assertEquals(1, s.popped(1)) // the user pressed Back
        s.show(1) // the app caught up: nothing more to do
        s.show(0) // closed inside the app
        s.show(1) // and opened again before the browser moved
        assertEquals(0, s.popped(0))
        assertEquals(listOf("push 1", "push 2", "go -1", "push 1"), calls)
    }

    @Test fun forwardAndReloadAreUndone() {
        val s = stack(start = 2) // reloaded two entries deep, the app starts on Home
        s.show(0)
        assertEquals(0, s.popped(0))
        assertEquals(0, s.popped(1)) // Forward
        assertEquals(listOf("go -2", "go -1"), calls)
    }

    @Test fun eachStepBackUndoesOneThing() {
        val ui = UiState()
        ui.tab = 3
        ui.open("notes")
        ui.openSheet("menu")
        assertEquals(3, ui.depth)
        ui.stepBack(); assertEquals(null, ui.sheet)
        ui.stepBack(); assertEquals(emptyList(), ui.pages.toList())
        ui.stepBack(); assertEquals(0, ui.tab)
        assertEquals(0, ui.depth)
    }

    @Test fun aBackThatOnlyAsksPutsTheHistoryEntryBack() {
        val s = stack(start = 1)
        s.show(1)
        assertEquals(1, s.popped(0)) // Back pressed: the app is asked to go back one step...
        s.show(1) // ...and stays one deep (it asked first), so the entry Back used up is pushed again
        assertEquals(listOf("push 1"), calls)
    }

    @Test fun typedTextIsAskedAboutBeforeTheSheetCloses() {
        val ui = UiState()
        ui.openSheet("task")
        ui.unsaved = true
        ui.stepBack()
        assertEquals(true, ui.asking) // the sheet stays until the user decides
        assertEquals("task", ui.sheet?.type)
        ui.closeSheet() // Discard
        assertEquals(null, ui.sheet)
        assertEquals(false, ui.unsaved || ui.asking)
    }
}
