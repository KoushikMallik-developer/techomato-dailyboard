package com.techomato.dailyboard.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.techomato.dailyboard.theme.Size as Type
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val MIN_MS = 1800L // long enough to see the logo build and the name, even when the app is ready sooner
private val Brand = Color(0xFFC8381F)
private val Deep = Color(0xFF8E2413)
private val Out = CubicBezierEasing(0.33f, 1f, 0.68f, 1f)
private val InOut = CubicBezierEasing(0.45f, 0f, 0.55f, 1f)

/** x, y, width, height and colour in a 120 box: the same picture as the system splash (res/drawable/ic_splash.xml), in the same spot. */
private class Block(val x: Float, val y: Float, val w: Float, val h: Float, val color: Color)
private val Blocks = listOf(Block(20f, 20f, 32.5f, 45f, Color.White), Block(67.5f, 20f, 32.5f, 25f, Deep), Block(67.5f, 60f, 32.5f, 40f, Color.White), Block(20f, 80f, 32.5f, 20f, Color.White))

/**
 * Takes over from the system splash: the four tiles collapse and spring back one by one, a light sweeps across, a glow breathes behind,
 * the name rises in, a shimmer shows loading, and it fades out once the app is ready. Follows the system light or dark setting,
 * like the system splash, because the saved theme is not loaded yet.
 */
@Composable
fun Splash(ready: Boolean, calm: Boolean, onGone: () -> Unit) {
    val dark = isSystemInDarkTheme()
    val tiles = remember { Blocks.map { Animatable(1f) } }
    val shine = remember { Animatable(0f) }
    val glow = remember { Animatable(0f) }
    val text = remember { Animatable(0f) }
    val sweep = remember { Animatable(0f) }
    val overlay = remember { Animatable(1f) }
    var waited by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        launch { delay(MIN_MS); waited = true }
        launch { delay(250); text.animateTo(1f, tween(500, easing = Out)) }
        if (calm) return@LaunchedEffect // less motion: the words still fade in; the glow, tile build, sweep and shimmer stay out
        launch { glow.animateTo(1f, tween(1000, easing = Out)) }
        tiles.forEachIndexed { i, v ->
            launch {
                delay(150L + i * 90)
                v.animateTo(0f, tween(140))
                v.animateTo(1f, spring(dampingRatio = 0.4f, stiffness = 500f))
            }
        }
        launch { delay(950); shine.animateTo(1f, tween(650, easing = InOut)) }
        sweep.animateTo(1f, infiniteRepeatable(tween(1100, easing = InOut)))
    }
    LaunchedEffect(ready, waited) {
        if (ready && waited) { overlay.animateTo(0f, tween(350, easing = CubicBezierEasing(0.5f, 0f, 0.75f, 0f))); onGone() }
    }

    BoxWithConstraints(
        Modifier.fillMaxSize()
            .graphicsLayer { alpha = overlay.value; scaleX = 1.05f - 0.05f * overlay.value; scaleY = scaleX }
            .background(if (dark) Color(0xFF141417) else Color.White)
            .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } } } // nothing behind can be tapped
            .clearAndSetSemantics { contentDescription = "DailyBoard by techomato" },
        Alignment.Center,
    ) {
        val middle = maxHeight / 2
        Canvas(Modifier.requiredSize(420.dp).graphicsLayer { alpha = glow.value; scaleX = 0.6f + 0.4f * glow.value; scaleY = scaleX }) {
            drawCircle(Brush.radialGradient(listOf(Brand.copy(alpha = if (dark) 0.38f else 0.2f), Brand.copy(alpha = 0f))))
        }
        Canvas(Modifier.size(120.dp)) {
            val u = size.width / 120f
            val face = Path().apply { addRoundRect(RoundRect(0f, 0f, size.width, size.height, CornerRadius(27.5f * u))) }
            clipPath(face) {
                drawRect(Brand)
                Blocks.forEachIndexed { i, b ->
                    scale(tiles[i].value, Offset((b.x + b.w / 2) * u, (b.y + b.h / 2) * u)) {
                        drawRoundRect(b.color, Offset(b.x * u, b.y * u), Size(b.w * u, b.h * u), CornerRadius(7.5f * u))
                    }
                }
                val x = (-90f + 240f * shine.value) * u
                rotate(20f, Offset(x + 18f * u, 60f * u)) { drawRect(Color.White.copy(alpha = 0.32f), Offset(x, -30f * u), Size(36f * u, 180f * u)) }
            }
        }
        Box(Modifier.align(Alignment.TopCenter).offset(y = middle + 96.dp).graphicsLayer { alpha = text.value; translationY = (1 - text.value) * 12.dp.toPx() }) {
            T("DailyBoard", size = 32.sp, weight = FontWeight.Bold, color = if (dark) Color(0xFFF1EFEA) else Color(0xFF17181C), tight = true)
        }
        Canvas(Modifier.align(Alignment.TopCenter).offset(y = middle + 152.dp).size(64.dp, 3.dp).graphicsLayer { alpha = text.value }) {
            val round = CornerRadius(2.dp.toPx())
            clipPath(Path().apply { addRoundRect(RoundRect(0f, 0f, size.width, size.height, round)) }) {
                drawRect(if (dark) Color(0xFF2A2B31) else Color(0xFFE7E4DE))
                drawRoundRect(Brand, Offset((-28 + 92 * sweep.value).dp.toPx(), 0f), Size(28.dp.toPx(), size.height), round)
            }
        }
        Box(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 28.dp).graphicsLayer { alpha = text.value }) {
            T("by techomato", size = Type.md, weight = FontWeight.Medium, color = if (dark) Color(0xFFA3A6AF) else Color(0xFF5B5F6A), wide = true)
        }
    }
}
