package com.techomato.dailyboard.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.techomato.dailyboard.res.Res
import com.techomato.dailyboard.res.inter_bold
import com.techomato.dailyboard.res.inter_medium
import com.techomato.dailyboard.res.inter_regular
import com.techomato.dailyboard.res.inter_semibold
import org.jetbrains.compose.resources.Font

/** Text sizes. */
object Size {
    val xs = 12.sp
    val md = 13.sp
    val base = 15.sp
    val lg = 17.sp
    val xl = 20.sp
    val xxl = 26.sp
    val xxxl = 32.sp
}

val LocalColors = staticCompositionLocalOf { Palettes.getValue("orange").dark }
val LocalFont = staticCompositionLocalOf<FontFamily> { FontFamily.Default }

/** theme: "system", "light" or "dark". */
@Composable
fun DailyBoardTheme(palette: String = "orange", theme: String = "dark", content: @Composable () -> Unit) {
    val dark = if (theme == "system") isSystemInDarkTheme() else theme == "dark"
    val p = Palettes[palette] ?: Palettes.getValue("orange")
    val inter = FontFamily(
        Font(Res.font.inter_regular, FontWeight.Normal),
        Font(Res.font.inter_medium, FontWeight.Medium),
        Font(Res.font.inter_semibold, FontWeight.SemiBold),
        Font(Res.font.inter_bold, FontWeight.Bold),
    )
    CompositionLocalProvider(LocalColors provides if (dark) p.dark else p.light, LocalFont provides inter, content = content)
}
