// The shared pieces every screen is built from.
package com.techomato.dailyboard.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import com.techomato.dailyboard.res.Res
import com.techomato.dailyboard.res.ionicons
import com.techomato.dailyboard.theme.*
import org.jetbrains.compose.resources.Font

private val Ease = CubicBezierEasing(0.33f, 1f, 0.68f, 1f) // ease-out cubic

@Composable
fun T(
    text: String,
    modifier: Modifier = Modifier,
    size: TextUnit = Size.base,
    weight: FontWeight = FontWeight.Normal,
    color: Color = LocalColors.current.ink,
    align: TextAlign = TextAlign.Start,
    tight: Boolean = false,
    wide: Boolean = false,
    strike: Boolean = false,
    lines: Int = Int.MAX_VALUE,
) = BasicText(
    text, modifier,
    TextStyle(
        color = color, fontSize = size, fontWeight = weight, fontFamily = LocalFont.current, textAlign = align,
        letterSpacing = if (tight) (-0.025).em else if (wide) 0.05.em else TextUnit.Unspecified,
        textDecoration = if (strike) TextDecoration.LineThrough else null,
    ),
    maxLines = lines, overflow = TextOverflow.Ellipsis,
)

/** An Ionicons glyph, the icon set the app has always used. Decorative: give the clickable around it a label. */
@Composable
fun Icon(name: String, size: Dp = 22.dp, color: Color = LocalColors.current.ink, modifier: Modifier = Modifier) {
    val text = IconCodes[name]?.let { it.toChar().toString() } ?: ""
    BasicText(text, modifier.clearAndSetSemantics {}, TextStyle(color = color, fontSize = with(LocalDensity.current) { size.toSp() }, fontFamily = FontFamily(Font(Res.font.ionicons))))
}

/** An outline while the keyboard has focus on what follows. Put it just before the clickable or toggleable, so a Tab press shows where you are. */
@Composable
fun Modifier.focusRing(): Modifier {
    var on by remember { mutableStateOf(false) }
    val keys = LocalInputModeManager.current.inputMode == InputMode.Keyboard
    val ink = LocalColors.current.ink
    return onFocusChanged { on = it.isFocused }.then(if (on && keys) Modifier.border(2.dp, ink, RoundedCornerShape(8.dp)) else Modifier)
}

/** Tappable, shrinking and fading a little while held. */
@Composable
fun Modifier.press(scale: Float = 0.97f, enabled: Boolean = true, role: Role? = Role.Button, label: String? = null, onClick: () -> Unit): Modifier {
    val source = remember { MutableInteractionSource() }
    val down by source.collectIsPressedAsState()
    return graphicsLayer { if (down) { scaleX = scale; scaleY = scale; alpha = 0.7f } }
        .then(if (label != null) Modifier.semantics { contentDescription = label } else Modifier)
        .focusRing()
        .clickable(source, null, enabled = enabled, role = role, onClick = onClick)
}

/** Hairline above a list row. A Card clips the first one away. */
fun Modifier.divider(color: Color): Modifier = drawBehind { val h = 1.dp.toPx(); drawLine(color, Offset(0f, -h / 2), Offset(size.width, -h / 2), h) }

fun Modifier.box(fill: Color, line: Color, radius: Dp): Modifier = clip(RoundedCornerShape(radius)).background(fill).border(1.dp, line, RoundedCornerShape(radius))

/** Scrolling screen with the app background and a 16px gutter. */
@Composable
fun Screen(wide: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    val layout = LocalLayout.current
    Column(Modifier.fillMaxSize().background(LocalColors.current.bg).verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(
            Modifier.widthIn(max = if (wide) layout.maxW else layout.narrowW).fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 48.dp),
            Arrangement.spacedBy(12.dp), content = content,
        )
    }
}

/** 28px brand-tinted tile that holds a widget icon. */
@Composable
fun IconTile(name: String) = Box(Modifier.size(28.dp).clip(RoundedCornerShape(8.dp)).background(LocalColors.current.brandSoft), Alignment.Center) {
    Icon(name, 16.dp, LocalColors.current.brandDeep)
}

/** Page title under the top bar: optional back link, big title, optional small action. */
@Composable
fun PageHead(title: String, back: (() -> Unit)? = null, action: Pair<String, () -> Unit>? = null) = Column {
    if (back != null) Box(Modifier.press(label = "Back", onClick = back).heightIn(min = 36.dp).padding(end = 16.dp), Alignment.CenterStart) { // back goes to whatever opened this page, not always Home
        T("‹ Back", size = Size.md, weight = FontWeight.SemiBold, color = LocalColors.current.brandDeep)
    }
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        T(title, Modifier.weight(1f), size = Size.xxl, weight = FontWeight.Bold, tight = true)
        if (action != null) Btn(action.first, action.second, small = true)
    }
}

/** On Home, each card sits inside this so its title row links to the widget page. */
data class CardLink(val icon: String, val open: () -> Unit)
val LocalCardLink = staticCompositionLocalOf<CardLink?> { null }

@Composable
fun Card(title: String? = null, small: String? = null, right: (@Composable () -> Unit)? = null, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val c = LocalColors.current
    val link = LocalCardLink.current
    val enter = remember { Animatable(0f) }
    LaunchedEffect(Unit) { enter.animateTo(1f, tween(300, easing = Ease)) }
    Column(
        Modifier.fillMaxWidth()
            .graphicsLayer { alpha = enter.value; translationY = (1 - enter.value) * 25.dp.toPx() }
            .box(c.card, c.line, 16.dp)
            .then(if (onClick != null) Modifier.focusRing().clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(16.dp),
    ) {
        if (title != null) Row(
            Modifier.fillMaxWidth()
                .then(if (link != null) Modifier.press(label = "Open $title", onClick = link.open) else Modifier)
                .heightIn(min = 28.dp),
            Arrangement.SpaceBetween, Alignment.CenterVertically,
        ) {
            Row(Modifier.weight(1f), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                if (link != null) IconTile(link.icon)
                T(title, Modifier.weight(1f, fill = false), weight = FontWeight.SemiBold, tight = true)
                if (link != null) Icon("chevron-forward", 16.dp, c.brandDeep)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                if (!small.isNullOrEmpty()) T(small, size = Size.xs, color = c.muted)
                right?.invoke()
            }
        }
        if (title != null) Spacer(Modifier.height(8.dp))
        Column(Modifier.fillMaxWidth().clipToBounds(), content = content)
    }
}

@Composable
fun Btn(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, ghost: Boolean = false, danger: Boolean = false, small: Boolean = false) {
    val c = LocalColors.current
    val shape = RoundedCornerShape(if (small) 8.dp else 12.dp)
    Box(
        modifier.press(onClick = onClick).clip(shape)
            .background(if (ghost) Color.Transparent else if (danger) c.bad else c.brand)
            .border(1.dp, if (ghost) c.line else Color.Transparent, shape)
            .heightIn(min = if (small) 32.dp else 44.dp).padding(horizontal = if (small) 12.dp else 16.dp, vertical = if (small) 7.dp else 0.dp),
        contentAlignment = Alignment.Center,
    ) { T(label, size = if (small) Size.md else Size.base, weight = FontWeight.SemiBold, color = if (ghost) c.ink else if (danger) c.card else c.brandInk) } // c.bad is pale in dark themes: the card colour reads on it in both
}

/** Small tappable text, at least 36 dp each way so close neighbours can be told apart. */
@Composable
fun LinkBtn(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = LocalColors.current.muted, a11y: String? = null) =
    Box(modifier.press(label = a11y, onClick = onClick).defaultMinSize(36.dp, 36.dp).padding(horizontal = 6.dp), Alignment.Center) { T(label, size = Size.xs, color = color) }

/** Segmented switch: options are (value, label). */
@Composable
fun <V> Seg(value: V, options: List<Pair<V, String>>, onChange: (V) -> Unit, modifier: Modifier = Modifier) {
    val c = LocalColors.current
    val inner = RoundedCornerShape(8.dp)
    Row(modifier.fillMaxWidth().box(c.soft, c.line, 12.dp).padding(3.dp), Arrangement.spacedBy(3.dp)) {
        options.forEach { (v, label) ->
            val on = v == value
            Box(
                Modifier.weight(1f).clip(inner).background(if (on) c.card else Color.Transparent)
                    .border(1.dp, if (on) c.line else Color.Transparent, inner)
                    .focusRing().selectable(on, role = Role.Tab) { onChange(v) }.heightIn(min = 44.dp),
                contentAlignment = Alignment.Center,
            ) { T(label, size = Size.md, weight = if (on) FontWeight.SemiBold else FontWeight.Medium, color = if (on) c.ink else c.muted) }
        }
    }
}

@Composable
fun Chip(label: String, onClick: () -> Unit, on: Boolean = false, a11y: String? = null) {
    val c = LocalColors.current
    // 32 dp tall and 36 wide at least, so a row of single letters (the weekdays) does not crowd
    Box(
        Modifier.press(0.94f, label = a11y, onClick = onClick).box(if (on) c.brand else Color.Transparent, if (on) c.brand else c.line, 100.dp).defaultMinSize(36.dp, 32.dp).padding(horizontal = 11.dp),
        Alignment.Center,
    ) { T(label, size = Size.xs, color = if (on) c.brandInk else c.muted) }
}

/** Row of wrapping chips. */
@Composable
fun Chips(content: @Composable FlowRowScope.() -> Unit) =
    FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp), Arrangement.spacedBy(6.dp), content = content)

@Composable
fun Check(on: Boolean, onToggle: () -> Unit, label: String) {
    val c = LocalColors.current
    val pop by animateFloatAsState(if (on) 1f else 0.5f, spring(dampingRatio = 0.45f, stiffness = 500f))
    val shape = RoundedCornerShape(6.dp)
    Box(
        Modifier.size(22.dp).clip(shape).background(if (on) c.brand else Color.Transparent).border(1.5.dp, if (on) c.brand else c.muted, shape)
            .focusRing().toggleable(on, role = Role.Checkbox) { onToggle() }.semantics { contentDescription = label },
        Alignment.Center,
    ) { if (on) Icon("checkmark", 16.dp, c.brandInk, Modifier.graphicsLayer { scaleX = pop; scaleY = pop }) }
}

/** Brand-coloured switch, 44x26. */
@Composable
fun Toggle(value: Boolean, onChange: (Boolean) -> Unit, label: String) {
    val c = LocalColors.current
    val track by animateColorAsState(if (value) c.brand else c.muted)
    val knob by animateDpAsState(if (value) 21.dp else 3.dp, spring(dampingRatio = 0.5f, stiffness = 300f))
    Box(
        Modifier.size(44.dp, 26.dp).clip(RoundedCornerShape(13.dp)).background(track)
            .focusRing().toggleable(value, role = Role.Switch) { onChange(it) }.semantics { contentDescription = label },
        Alignment.CenterStart,
    ) { Box(Modifier.offset(x = knob).size(20.dp).clip(RoundedCornerShape(10.dp)).background(Color.White)) }
}

/** Progress bar. tone: "warn", "bad" or nothing (brand, green once full). */
@Composable
fun Bar(pct: Double, tone: String = "") {
    val c = LocalColors.current
    val p = pct.toFloat().coerceIn(0f, 100f)
    val w by animateFloatAsState(p / 100f, tween(600, easing = Ease))
    Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(c.soft)) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(w).background(if (tone == "bad") c.bad else if (tone == "warn") c.warn else if (p >= 100f) c.ok else c.brand))
    }
}

@Composable
fun Empty(text: String) = T(text, Modifier.fillMaxWidth().padding(vertical = 16.dp), color = LocalColors.current.muted, align = TextAlign.Center)

/** Equal boxes of (value, caption). */
@Composable
fun Stats(items: List<Pair<String, String>>) = Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), Arrangement.spacedBy(8.dp)) {
    val c = LocalColors.current
    items.forEach { (v, l) ->
        Column(Modifier.weight(1f).fillMaxHeight().box(c.card, c.line, 12.dp).padding(12.dp)) {
            T(v, size = Size.xl, weight = FontWeight.Bold)
            T(l, size = Size.xs, color = c.muted)
        }
    }
}

/** Small status pill. Tones: "ok" green, "m" amber, "h" red, "b" brand, "" neutral. */
@Composable
fun Tag(label: String, tone: String = "") {
    val c = LocalColors.current
    val (bg, fg) = when (tone) { "ok" -> c.okSoft to c.ok; "m" -> c.warnSoft to c.warn; "h" -> c.badSoft to c.bad; "b" -> c.brandSoft to c.brandDeep; else -> c.soft to c.muted }
    Box(Modifier.clip(RoundedCornerShape(6.dp)).background(bg).padding(horizontal = 6.dp, vertical = 2.dp)) {
        T(label.uppercase(), size = Size.xs, weight = FontWeight.SemiBold, color = fg, wide = true)
    }
}

@Composable
fun Input(
    value: String,
    onChange: (String) -> Unit,
    placeholder: String,
    label: String,
    modifier: Modifier = Modifier,
    secret: Boolean = false,
    keyboard: KeyboardOptions = KeyboardOptions.Default,
    actions: KeyboardActions = KeyboardActions.Default,
    lines: Int = 1,
    max: Int = Int.MAX_VALUE,
) {
    val c = LocalColors.current
    BasicTextField(
        value, { if (it.length <= max || it.length < value.length) onChange(it) },
        modifier.fillMaxWidth().semantics { contentDescription = label },
        singleLine = lines == 1,
        minLines = lines,
        textStyle = TextStyle(color = c.ink, fontSize = Size.base, fontFamily = LocalFont.current),
        cursorBrush = SolidColor(c.brand),
        keyboardOptions = keyboard,
        keyboardActions = actions,
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
        decorationBox = { field ->
            Box(
                Modifier.box(c.soft, c.edge, 8.dp).heightIn(min = 44.dp).padding(horizontal = 12.dp, vertical = 10.dp),
                contentAlignment = if (lines == 1) Alignment.CenterStart else Alignment.TopStart,
            ) {
                if (value.isEmpty()) T(placeholder, color = c.muted)
                field()
            }
        },
    )
}

/** Input and an Add button on one line. */
@Composable
fun QuickAdd(value: String, onChange: (String) -> Unit, onAdd: () -> Unit, placeholder: String, extra: (@Composable () -> Unit)? = null) =
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Input(
            value, onChange, placeholder, placeholder, Modifier.weight(1f), max = 100,
            keyboard = KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Done), actions = KeyboardActions(onDone = { onAdd() }),
        )
        extra?.invoke()
        Btn("Add", onAdd)
    }

/** Tappable list row: title and sub on the left, tag or value on the right. */
@Composable
fun ListRow(title: String, sub: String? = null, onClick: (() -> Unit)? = null, done: Boolean = false, right: (@Composable () -> Unit)? = null) {
    val c = LocalColors.current
    Row(
        Modifier.fillMaxWidth().divider(c.line).then(if (onClick != null) Modifier.press(onClick = onClick) else Modifier).heightIn(min = 44.dp).padding(vertical = 10.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            T(title, weight = FontWeight.Medium, color = if (done) c.muted else c.ink, strike = done)
            if (!sub.isNullOrEmpty()) T(sub, size = Size.xs, color = c.muted)
        }
        right?.invoke()
    }
}

@Composable
fun Day(label: String, right: String? = null) = Row(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 2.dp), Arrangement.SpaceBetween) {
    T(label.uppercase(), size = Size.xs, weight = FontWeight.SemiBold, color = LocalColors.current.muted, wide = true)
    if (right != null) T(right, size = Size.xs, color = LocalColors.current.muted)
}

@Composable
fun Note(text: String, color: Color = LocalColors.current.muted, center: Boolean = false) =
    T(text, if (center) Modifier.fillMaxWidth() else Modifier, size = Size.xs, color = color, align = if (center) TextAlign.Center else TextAlign.Start)

@Composable
fun BigNum(label: String, value: String) = Column {
    T(label, size = Size.xs, color = LocalColors.current.muted)
    T(value, size = Size.xl, weight = FontWeight.Bold)
}
