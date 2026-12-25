package com.techomato.dailyboard.app

/**
 * Keeps the browser's history as deep as the app is (steps away from Home), so its Back button walks the app back.
 * push adds a history entry numbered with its depth; go moves through history, and reports back later through [popped].
 */
class BackStack(private var at: Int, private val push: (Int) -> Unit, private val go: (Int) -> Unit) {
    private var want = 0
    private var moving = false // a go() is on its way: history must not be touched until it lands

    fun show(depth: Int) { want = depth; settle() }

    /** The browser landed on the entry numbered [depth]. Returns how many steps the app has to go back. */
    fun popped(depth: Int): Int {
        at = depth
        val byUser = !moving
        moving = false
        if (byUser && depth < want) return (want - depth).also { want = depth }
        settle() // our own move, or the Forward button, which cannot reopen what was closed
        return 0
    }

    private fun settle() {
        if (moving) return
        while (at < want) push(++at)
        if (at > want) { moving = true; go(want - at) }
    }
}
