package com.techomato.dailyboard.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size as Px
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.techomato.dailyboard.theme.LocalColors
import com.techomato.dailyboard.theme.Size

/** The four masonry tiles, same geometry as assets/brand/logo.svg. */
@Composable
fun Logo(size: Dp) {
    val c = LocalColors.current
    // Graphite dark has brandDeep == brand, which would hide the accent tile.
    val accent = if (c.brandDeep == c.brand) c.brandInk else c.brandDeep
    Canvas(Modifier.size(size)) {
        val u = this.size.width / 24f
        fun tile(x: Float, y: Float, w: Float, h: Float, r: Float, color: Color, alpha: Float = 1f) =
            drawRoundRect(color, Offset(x * u, y * u), Px(w * u, h * u), CornerRadius(r * u), alpha = alpha)
        tile(0f, 0f, 24f, 24f, 5.5f, c.brand)
        tile(4f, 4f, 6.5f, 9f, 1.5f, c.brandInk)
        tile(13.5f, 4f, 6.5f, 5f, 1.5f, accent, 0.55f)
        tile(13.5f, 12f, 6.5f, 8f, 1.5f, c.brandInk)
        tile(4f, 16f, 6.5f, 4f, 1.5f, c.brandInk)
    }
}

/** Brand header plus a card, shared by the sign-in and verify-email screens. */
@Composable
fun AuthShell(below: String? = null, content: @Composable ColumnScope.() -> Unit) {
    val c = LocalColors.current
    Column(Modifier.fillMaxSize().background(c.bg).imePadding().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(
            Modifier.fillMaxWidth().background(c.brand, RoundedCornerShape(bottomStart = 36.dp, bottomEnd = 36.dp))
                .statusBarsPadding().padding(start = 24.dp, end = 24.dp, top = 40.dp, bottom = 72.dp),
            Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally,
        ) {
            Box(Modifier.size(84.dp).background(c.brandInk, RoundedCornerShape(24.dp)), contentAlignment = Alignment.Center) { Logo(60.dp) }
            T("DailyBoard", size = Size.xxxl, weight = FontWeight.Bold, color = c.brandInk)
            T("Plan. Track. Remember.", color = c.brandInk.copy(alpha = 0.9f))
        }
        val card = RoundedCornerShape(16.dp)
        Column(
            Modifier.offset(y = (-48).dp).padding(horizontal = 16.dp).widthIn(max = 440.dp).fillMaxWidth()
                .clip(card).background(c.card).border(1.dp, c.line, card).padding(20.dp),
            Arrangement.spacedBy(20.dp), content = content,
        )
        if (below != null) T(below, Modifier.offset(y = (-28).dp).widthIn(max = 440.dp).padding(horizontal = 40.dp), size = Size.xs, color = c.muted, align = TextAlign.Center)
        Box(Modifier.navigationBarsPadding())
    }
}
