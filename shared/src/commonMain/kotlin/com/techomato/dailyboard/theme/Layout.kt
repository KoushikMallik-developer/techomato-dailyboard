package com.techomato.dailyboard.theme

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Width breakpoints: phone, tablet (600), desktop (1024). */
data class Layout(val width: Dp) {
    private val tablet = width >= 600.dp
    private val desktop = width >= 1024.dp
    val maxW = if (desktop) 1040.dp else if (tablet) 680.dp else 440.dp
    val narrowW = if (tablet) 680.dp else 440.dp
    val sheetW = if (tablet) 560.dp else 440.dp
    val tileCols = if (desktop) 4 else if (tablet) 3 else 2
    val homeCols = if (desktop) 2 else 1
}

val LocalLayout = staticCompositionLocalOf { Layout(400.dp) }
