// Small charts, themed through the palette. Each carries a one-line text summary for screen readers.
package com.techomato.dailyboard.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size as GSize
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.techomato.dailyboard.data.Pt
import com.techomato.dailyboard.data.num
import com.techomato.dailyboard.theme.LocalColors
import com.techomato.dailyboard.theme.Size
import kotlin.math.roundToInt

/** Vertical bars with an optional dashed target line. Labels show on every bar for a week, every fifth for longer spans. */
@Composable
fun Columns(data: List<Pt>, label: String, fmt: (Double) -> String = ::num, target: Double = 0.0, height: Dp = 112.dp, top: Double = 0.0, peak: Boolean = false) {
    val c = LocalColors.current
    val n = data.size
    val max = maxOf(1.0, top, target, data.maxOfOrNull { it.v } ?: 0.0)
    val gap = if (n > 14) 2.dp else 6.dp
    val summary = "$label. Highest ${fmt(data.maxOfOrNull { it.v } ?: 0.0)}, average ${fmt(if (n > 0) data.sumOf { it.v } / n else 0.0)}" + (if (target > 0) ", target ${fmt(target)}" else "") + "."
    Column(Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = summary }) {
        if (peak) T(fmt(max), Modifier.padding(bottom = 4.dp), size = Size.xs, color = c.muted)
        Box(Modifier.fillMaxWidth().height(height)) {
            Row(Modifier.fillMaxSize(), Arrangement.spacedBy(gap), Alignment.Bottom) {
                data.forEach { d ->
                    val h = if (d.v > 0) maxOf(3.dp, height * (d.v / max).toFloat()) else 0.dp
                    Box(Modifier.weight(1f).height(h).alpha(if (d.hi) 1f else 0.8f).clip(RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp)).background(c.brand))
                }
            }
            if (target > 0) Canvas(Modifier.fillMaxSize()) {
                val y = size.height * (1 - (target / max).toFloat())
                drawLine(c.muted, Offset(0f, y), Offset(size.width, y), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f)))
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), Arrangement.spacedBy(gap)) {
            data.forEachIndexed { i, d ->
                Box(Modifier.weight(1f).height(16.dp), Alignment.TopCenter) {
                    if (n <= 8 || (n - 1 - i) % 5 == 0) T(d.l, Modifier.requiredWidth(28.dp), size = Size.xs, color = c.muted, align = TextAlign.Center, lines = 1)
                }
            }
        }
    }
}

/** Bars with the highest value written above. */
@Composable
fun Bars(data: List<Pt>, fmt: (Double) -> String = ::num, target: Double = 0.0) = Columns(data, "Bar chart", fmt, target, height = 124.dp, peak = true)

/** A line through the points that have a value; days without one are skipped. */
@Composable
fun Trend(values: List<Double?>, label: String, min: Double? = null, max: Double? = null, fmt: (Double) -> String = ::num, height: Dp = 96.dp) {
    val c = LocalColors.current
    val nums = values.filterNotNull()
    if (nums.isEmpty()) return
    val lo = min ?: nums.min()
    val top = max ?: nums.max()
    val hi = if (top == lo) lo + 1 else top
    val summary = "$label. Latest ${fmt(nums.last())}, lowest ${fmt(nums.min())}, highest ${fmt(nums.max())}."
    Canvas(Modifier.fillMaxWidth().height(height).clearAndSetSemantics { contentDescription = summary }) {
        val pad = 6.dp.toPx()
        fun x(i: Int) = if (values.size < 2) size.width / 2 else pad + i.toFloat() / (values.size - 1) * (size.width - 2 * pad)
        fun y(v: Double) = pad + (1 - ((v - lo) / (hi - lo)).toFloat()) * (size.height - 2 * pad)
        val pts = values.mapIndexedNotNull { i, v -> v?.let { Offset(x(i), y(it)) } }
        drawLine(c.line, Offset(0f, size.height - 1), Offset(size.width, size.height - 1), 1.dp.toPx())
        if (pts.size > 1) {
            val path = Path().apply { moveTo(pts[0].x, pts[0].y); pts.drop(1).forEach { lineTo(it.x, it.y) } }
            drawPath(path, c.brand, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        if (pts.size <= 31) pts.forEachIndexed { i, p -> drawCircle(c.brand, (if (i == pts.lastIndex) 4.dp else 2.5.dp).toPx(), p) }
    }
}

data class Part(val label: String, val v: Double, val text: String)

/** Ring split into parts, with a legend beside it. Colours come from the palette in a fixed order. */
@Composable
fun Donut(parts: List<Part>, label: String, size: Dp = 116.dp) {
    val c = LocalColors.current
    val total = parts.sumOf { it.v }
    if (total <= 0) return
    val colors = listOf(c.brand, c.ok, c.warn, c.bad, if (c.brandDeep == c.brand) c.ring else c.brandDeep, c.muted) // graphite dark has brandDeep == brand
    val summary = "$label. " + parts.joinToString(", ") { "${it.label} ${(it.v / total * 100).roundToInt()} percent" } + "."
    Row(Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = summary }, Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
        Canvas(Modifier.size(size)) {
            val w = 14.dp.toPx()
            val inset = 8.dp.toPx()
            val box = GSize(this.size.width - inset * 2, this.size.height - inset * 2)
            val gap = 2.dp.toPx() / (kotlin.math.PI.toFloat() * box.width) * 360
            drawArc(c.soft, 0f, 360f, false, Offset(inset, inset), box, style = Stroke(w))
            var from = -90f
            parts.forEachIndexed { i, p ->
                val sweep = (p.v / total * 360).toFloat()
                drawArc(colors[i % colors.size], from, (sweep - gap).coerceAtLeast(0f), false, Offset(inset, inset), box, style = Stroke(w))
                from += sweep
            }
        }
        Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp)) {
            parts.forEachIndexed { i, p ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(colors[i % colors.size]))
                    T(p.label, Modifier.weight(1f), size = Size.md, lines = 1)
                    T(p.text, size = Size.md, weight = FontWeight.SemiBold)
                }
            }
        }
    }
}

/** Line chart for weight, with its range written above and below. */
@Composable
fun LineChart(values: List<Double>, unit: String) {
    val c = LocalColors.current
    val lo = values.min() - 0.3
    val hi = values.max() + 0.3
    Column(Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = "Weight from ${num(values.first())} to ${num(values.last())} $unit" }) {
        T("${num(hi)} $unit", size = Size.xs, color = c.muted)
        Trend(values, "Weight", lo, hi, height = 84.dp)
        T("${num(lo)} $unit", size = Size.xs, color = c.muted)
    }
}
