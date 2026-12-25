import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import com.techomato.dailyboard.theme.Palettes
import com.techomato.dailyboard.theme.edge
import kotlin.test.Test
import kotlin.test.assertTrue

private fun ratio(a: Color, b: Color): Float {
    val (hi, lo) = listOf(a.luminance(), b.luminance()).sortedDescending()
    return (hi + 0.05f) / (lo + 0.05f)
}

/** Every palette, light and dark: the colours that a new theme must not break. */
class ContrastTest {
    private val all = Palettes.flatMap { (id, p) -> listOf("$id light" to p.light, "$id dark" to p.dark) }

    @Test fun textOnADangerButtonCanBeRead() = all.forEach { (name, c) -> assertTrue(ratio(c.card, c.bad) >= 4.5f, name) }

    @Test fun textBoxOutlineCanBeSeen() = all.forEach { (name, c) ->
        val line = c.edge.compositeOver(c.soft) // drawn over the box's own fill
        listOf(c.card, c.bg, c.soft).forEach { assertTrue(ratio(line, it) >= 3f, name) }
    }
}
