package com.bit128.bitsports.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.bit128.bitsports.*
import kotlin.math.roundToInt

// The pixel control kit. Every edge here is drawn in whole "art pixels" (1dp, rounded to whole
// screen pixels), so bevels, steps and shadows land on the pixel grid and stay crisp: a 1px
// highlight on top and left, a 1px shade on bottom and right, a hard 2px drop shadow, and
// corners cut in one-pixel steps instead of rounded.

/** One art pixel in screen pixels: 1dp rounded to a whole number, never zero. */
internal fun Density.artPixel(): Float = 1.dp.toPx().roundToInt().coerceAtLeast(1).toFloat()

/** One art pixel in screen pixels, for composables. */
@Composable
internal fun pixelUnit(): Float = with(LocalDensity.current) { artPixel() }

/**
 * A rectangle with [steps] one-pixel stair steps cut from each corner: the pixel-art take on a
 * rounded corner. [topOnly] keeps the bottom corners square (for sheets).
 */
class PixelShape(private val steps: Int = 2, private val topOnly: Boolean = false) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val u = density.artPixel()
        val n = steps.coerceAtLeast(0)
        val w = size.width
        val h = size.height
        val b = if (topOnly) 0 else n
        val p = Path().apply {
            moveTo(n * u, 0f)
            lineTo(w - n * u, 0f)
            for (i in 1..n) { lineTo(w - (n - i + 1) * u, i * u); lineTo(w - (n - i) * u, i * u) }
            lineTo(w, h - b * u)
            for (i in 1..b) { lineTo(w - (i - 1) * u, h - (b - i) * u); lineTo(w - i * u, h - (b - i) * u) }
            lineTo(b * u, h)
            for (i in 1..b) { lineTo((b - i + 1) * u, h - i * u); lineTo((b - i) * u, h - i * u) }
            lineTo(0f, n * u)
            for (i in 1..n) { lineTo(i * u, (n - i + 1) * u); lineTo(i * u, (n - i) * u) }
            close()
        }
        return Outline.Generic(p)
    }
}

/** Fills a rectangle with [n] one-pixel steps cut from each corner, as whole-pixel rects. */
internal fun DrawScope.stepRect(color: Color, x: Float, y: Float, w: Float, h: Float, n: Int, u: Float, squareBottom: Boolean = false) {
    if (w <= 0f || h <= 0f) return
    val k = n.coerceAtLeast(0)
    val kb = if (squareBottom) 0 else k
    // The body, then each stepped row at the top and bottom.
    drawRect(color, Offset(x, y + k * u), Size(w, (h - (k + kb) * u).coerceAtLeast(0f)))
    for (i in 0 until k) {
        val inset = (k - i) * u
        drawRect(color, Offset(x + inset, y + i * u), Size(w - 2 * inset, u))
    }
    for (i in 0 until kb) {
        val inset = (kb - i) * u
        drawRect(color, Offset(x + inset, y + h - (i + 1) * u), Size(w - 2 * inset, u))
    }
}

/**
 * A pixel panel: a [face] with stepped corners, an optional 1px [hi]ghlight on the inside
 * top/left edges and [shade] on the inside bottom/right, all behind the content, and a 1px
 * [border] drawn over the content so full-width rows inside never cover it.
 */
internal fun Modifier.pixelPanel(
    face: Color,
    border: Color?,
    hi: Color? = null,
    shade: Color? = null,
    steps: Int = 2,
    squareBottom: Boolean = false,
): Modifier = drawWithContent {
    drawPanelBack(face, border != null, hi, shade, steps, 0f, size.height, squareBottom)
    drawContent()
    if (border != null) drawStepRing(border, 0f, size.width, size.height, steps, artPixel(), squareBottom)
}

/** The 1px outline of a stepped rectangle, as whole-pixel rects. */
internal fun DrawScope.drawStepRing(color: Color, top: Float, w: Float, h: Float, steps: Int, u: Float, squareBottom: Boolean = false) {
    val n = steps.coerceAtLeast(0)
    val b = if (squareBottom) 0 else n
    drawRect(color, Offset(n * u, top), Size(w - 2 * n * u, u))
    drawRect(color, Offset(b * u, top + h - u), Size(w - 2 * b * u, u))
    drawRect(color, Offset(0f, top + n * u), Size(u, h - (n + b) * u))
    drawRect(color, Offset(w - u, top + n * u), Size(u, h - (n + b) * u))
    for (i in 1 until n) {
        drawRect(color, Offset((n - i) * u, top + i * u), Size(u, u))
        drawRect(color, Offset(w - (n - i + 1) * u, top + i * u), Size(u, u))
    }
    for (i in 1 until b) {
        drawRect(color, Offset((b - i) * u, top + h - (i + 1) * u), Size(u, u))
        drawRect(color, Offset(w - (b - i + 1) * u, top + h - (i + 1) * u), Size(u, u))
    }
}

private fun DrawScope.drawPanelBack(
    face: Color, bordered: Boolean, hi: Color?, shade: Color?, steps: Int, top: Float, height: Float, squareBottom: Boolean = false,
) {
    val u = artPixel()
    val w = size.width
    stepRect(face, 0f, top, w, height, steps, u, squareBottom)
    if (!bordered) return
    val inner = (steps - 1).coerceAtLeast(0) * u
    if (hi != null) {
        drawRect(hi, Offset(u + inner, top + u), Size(w - 2 * u - 2 * inner, u))
        drawRect(hi, Offset(u, top + u + inner), Size(u, height - 2 * u - 2 * inner))
    }
    if (shade != null) {
        drawRect(shade, Offset(u + inner, top + height - 2 * u), Size(w - 2 * u - 2 * inner, u))
        drawRect(shade, Offset(w - 2 * u, top + u + inner), Size(u, height - 2 * u - 2 * inner))
    }
}

private fun DrawScope.drawPanel(
    face: Color, border: Color?, hi: Color?, shade: Color?, steps: Int, top: Float, height: Float, squareBottom: Boolean = false,
) {
    drawPanelBack(face, border != null, hi, shade, steps, top, height, squareBottom)
    if (border != null) drawStepRing(border, top, size.width, height, steps, artPixel(), squareBottom)
}

// ---------- buttons ----------

enum class PixelButtonKind {
    /** The accent block: the one thing to press on a card. */
    Filled,
    /** A raised grey block: everything else. */
    Outline,
    /** Just the words, for small secondary actions. */
    Quiet,
}

/**
 * A raised pixel button. It sits on a hard 2px shadow; pressing it pushes the face down a pixel
 * onto the shadow. No ripple: the press is the feedback.
 */
@Composable
fun PixelButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    kind: PixelButtonKind = PixelButtonKind.Outline,
    enabled: Boolean = true,
    icon: String? = null,
    selected: Boolean = false,
    textColor: Color? = null,
    height: Dp = 44.dp,
    sub: String? = null,
    subColor: Color? = null,
) {
    PixelButtonFrame(onClick, modifier, kind, enabled, selected, height) { ink ->
        val c = textColor ?: ink
        if (icon != null) {
            PixelIcon(icon, c, 12.dp)
            Spacer(Modifier.width(8.dp))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text, color = c, style = Type.Body, fontWeight = FontWeight.Bold,
                maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
            )
            if (sub != null) Text(sub, color = subColor ?: if (kind == PixelButtonKind.Filled) c else Muted, style = Type.Caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** The button body, for content that isn't a single line of text. [content] gets the ink colour. */
@Composable
fun PixelButtonFrame(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    kind: PixelButtonKind = PixelButtonKind.Outline,
    enabled: Boolean = true,
    selected: Boolean = false,
    height: Dp = 44.dp,
    contentPadding: PaddingValues = PaddingValues(horizontal = 14.dp),
    content: @Composable RowScope.(ink: Color) -> Unit,
) {
    val accent = Color(LocalUi.current.accent)
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val down = pressed && enabled
    val u = pixelUnit()
    val raised = kind != PixelButtonKind.Quiet
    val look = when {
        kind == PixelButtonKind.Quiet -> Look(Color.Transparent, Color.Transparent, null, null, if (enabled) Muted else Dim)
        !enabled -> Look(Card, Line, null, null, Dim)
        kind == PixelButtonKind.Filled -> Look(accent, accent.darker(0.55f), accent.lighter(0.45f), accent.darker(0.2f), accent.ink())
        else -> Look(if (down || selected) Card4 else Card2, if (selected) accent else Line2, Hi2, Shade, TextInk)
    }
    val drop = if (raised) 2.dp else 0.dp
    Box(
        modifier
            .heightIn(min = height)
            .clickable(source, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .drawBehind {
                if (!raised) return@drawBehind
                val s = 2 * u
                val faceH = size.height - s
                if (enabled && !down) stepRect(DropShadow, 0f, s, size.width, faceH, 2, u)
                drawPanel(look.face, look.border, if (down) null else look.hi, look.shade, 2, if (down) u else 0f, faceH)
            }
            .padding(bottom = drop),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier
                .offset { IntOffset(0, if (down && raised) u.roundToInt() else 0) }
                .padding(contentPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) { content(look.ink) }
    }
}

private data class Look(val face: Color, val border: Color, val hi: Color?, val shade: Color?, val ink: Color)

// ---------- toggle ----------

/**
 * A pixel switch: a sunken track and a square block that steps across it one whole pixel at a
 * time. Lit in the accent when on.
 */
@Composable
fun PixelToggle(checked: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val accent = Color(LocalUi.current.accent)
    val t by animateFloatAsState(if (checked) 1f else 0f, tween(140, easing = LinearEasing), label = "toggle")
    Box(
        modifier
            .size(width = 52.dp, height = 48.dp)
            .toggleable(checked, remember { MutableInteractionSource() }, indication = null, enabled = enabled, role = Role.Switch, onValueChange = onChange),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(width = 44.dp, height = 24.dp)) {
            val u = artPixel()
            val w = (size.width / u).toInt() * u
            val h = (size.height / u).toInt() * u
            // Track: sunken, so dark on top and light below.
            val trackFace = if (checked) accent.darker(0.6f) else Ground
            stepRect(if (checked) accent.darker(0.3f) else Line2, 0f, 0f, w, h, 2, u)
            stepRect(trackFace, u, u, w - 2 * u, h - 2 * u, 1, u)
            drawRect(Shade.copy(alpha = 0.9f), Offset(2 * u, u), Size(w - 4 * u, u))
            // Thumb: a raised block, stepping in whole pixels.
            val pad = 3 * u
            val thumb = h - 2 * pad
            val travel = w - 2 * pad - thumb
            val x = pad + (t * travel / u).roundToInt() * u
            val face = if (!enabled) Line2 else if (checked) accent else Muted
            stepRect(face.darker(0.5f), x, pad, thumb, thumb, 1, u)
            stepRect(face, x + u, pad + u, thumb - 2 * u, thumb - 2 * u, 0, u)
            drawRect(face.lighter(0.5f), Offset(x + u, pad + u), Size(thumb - 2 * u, u))
            drawRect(face.lighter(0.5f), Offset(x + u, pad + u), Size(u, thumb - 2 * u))
            // A grip of three pixels on the thumb.
            val gy = pad + thumb / 2 - u / 2
            for (i in -1..1) drawRect(face.darker(0.4f), Offset(x + thumb / 2 + i * 2 * u - u / 2, gy), Size(u, u))
        }
    }
}

// ---------- text field ----------

/** A sunken pixel text box: dark on top and left, lit border in the accent while you type. */
@Composable
fun PixelTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    singleLine: Boolean = true,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    textStyle: TextStyle = Type.Body,
    compact: Boolean = false,
) {
    val accent = Color(LocalUi.current.accent)
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    BasicTextField(
        value = value, onValueChange = onValueChange, modifier = modifier, enabled = enabled,
        textStyle = textStyle.copy(color = if (enabled) TextInk else Dim),
        keyboardOptions = keyboardOptions, singleLine = singleLine, visualTransformation = visualTransformation,
        cursorBrush = SolidColor(accent), interactionSource = source,
        decorationBox = { inner ->
            Box(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = if (compact) 40.dp else 48.dp)
                    .pixelPanel(
                        face = if (enabled) Card2 else Card, border = if (focused) accent else Line2,
                        hi = Ground, shade = if (enabled) Hi else null, steps = 2,
                    )
                    .padding(horizontal = if (compact) 10.dp else 14.dp, vertical = 10.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (value.isEmpty()) Text(placeholder, color = Dim, style = textStyle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                inner()
            }
        },
    )
}

// ---------- dialog and sheet ----------

/** A pixel window over the screen: stepped frame, headline, your content, and a Close. */
@Composable
fun PixelDialog(title: String, onDismiss: () -> Unit, dismissLabel: String = "Close", content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        val u = pixelUnit()
        Column(
            Modifier
                .fillMaxWidth()
                .drawBehind { stepRect(DropShadow, 3 * u, 3 * u, size.width - 3 * u, size.height - 3 * u, 2, u) }
                .padding(end = 3.dp, bottom = 3.dp)
                .pixelPanel(face = Card, border = Line2, hi = Hi2, shade = Shade, steps = 2)
                .padding(20.dp),
        ) {
            Heading(title.uppercase())
            Spacer(Modifier.height(14.dp))
            content()
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                PixelButton(dismissLabel, onDismiss, kind = PixelButtonKind.Quiet)
            }
        }
    }
}

/** The bottom sheet in pixel dress: square stepped top, a lit top edge and a pixel grip. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PixelSheet(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Card,
        contentColor = TextInk,
        tonalElevation = 0.dp,
        scrimColor = Scrim,
        shape = PixelShape(steps = 2, topOnly = true),
        dragHandle = { PixelGrip() },
        content = content,
    )
}

@Composable
private fun PixelGrip() {
    Canvas(Modifier.fillMaxWidth().height(28.dp)) {
        val u = artPixel()
        // The lit top edge of the sheet, inside its stepped corners.
        drawRect(Line2, Offset(2 * u, 0f), Size(size.width - 4 * u, u))
        drawRect(Hi, Offset(u, u), Size(size.width - 2 * u, u))
        // Two dotted rows of grip, centred.
        val dots = 9
        val step = 3 * u
        val x0 = ((size.width - (dots * step - u)) / 2 / u).toInt() * u
        val y0 = ((size.height / 2 - 2 * u) / u).toInt() * u
        for (row in 0..1) for (i in 0 until dots) {
            drawRect(Line2, Offset(x0 + i * step + row * u, y0 + row * 2 * u), Size(2 * u, u))
        }
    }
}

// ---------- rules, icons and states ----------

/** A one-pixel dashed rule, in place of a hairline divider. */
@Composable
fun PixelRule(modifier: Modifier = Modifier, color: Color = Rule) {
    Canvas(modifier.fillMaxWidth().height(1.dp)) {
        val u = artPixel()
        var x = 0f
        while (x < size.width) {
            drawRect(color, Offset(x, 0f), Size(minOf(2 * u, size.width - x), u))
            x += 4 * u
        }
    }
}

/** A small caps label with a pixel icon before it. */
@Composable
fun IconLabel(icon: String, text: String, color: Color = Muted, iconAfter: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (!iconAfter) { PixelIcon(icon, color, 10.dp); Spacer(Modifier.width(5.dp)) }
        Label(text, color)
        if (iconAfter) { Spacer(Modifier.width(5.dp)); PixelIcon(icon, color, 10.dp) }
    }
}

/**
 * The loading animation: a pixel puck sliding back and forth along a strip of ice, a Zamboni
 * sweep of freshly cleaned ice behind it. Cells are whole screen pixels.
 */
@Composable
fun PuckSweep(modifier: Modifier = Modifier, color: Color = Color(LocalUi.current.accent)) {
    val tr = rememberInfiniteTransition(label = "sweep")
    val t by tr.animateFloat(0f, 1f, infiniteRepeatable(tween(1400, easing = LinearEasing)), label = "puck")
    Canvas(modifier.size(width = 56.dp, height = 14.dp)) {
        val cell = (2.dp.toPx()).roundToInt().coerceAtLeast(1).toFloat()
        val cols = (size.width / cell).toInt()
        val rows = (size.height / cell).toInt()
        val ox = ((size.width - cols * cell) / 2).toInt().toFloat()
        val oy = ((size.height - rows * cell) / 2).toInt().toFloat()
        fun cellAt(x: Int, y: Int, c: Color) = drawRect(c, Offset(ox + x * cell, oy + y * cell), Size(cell, cell))
        val puckW = 4
        val span = cols - puckW
        // Ping-pong across the ice, one whole cell per step.
        val step = (t * span * 2).toInt()
        val forward = step < span
        val px = if (forward) step else span * 2 - step
        val ice = rows - 1
        // The ice: dashed, and freshly swept (brighter) where the puck has just been.
        for (x in 0 until cols) {
            val swept = if (forward) x < px else x >= px + puckW
            cellAt(x, ice, if (swept) Line2 else if (x % 2 == 0) Line else Color.Transparent)
        }
        // A short trail of fading cells behind the puck.
        for (k in 1..3) {
            val tx = if (forward) px - k else px + puckW - 1 + k
            if (tx in 0 until cols) cellAt(tx, ice - 2, color.copy(alpha = 0.6f / k))
        }
        // The puck: 4x2 with a lit top edge.
        val py = ice - 3
        for (x in 0 until puckW) {
            cellAt(px + x, py, if (x == 0 || x == puckW - 1) TextInk.copy(alpha = 0.7f) else TextInk)
            cellAt(px + x, py + 1, Muted)
        }
    }
}

/** A loading line: the puck sweep and what's on its way. [inset] pads it like a line in a card. */
@Composable
fun PixelLoading(text: String, modifier: Modifier = Modifier, inset: Boolean = true) {
    Row(modifier.fillMaxWidth().padding(horizontal = if (inset) 16.dp else 0.dp, vertical = if (inset) 22.dp else 12.dp), verticalAlignment = Alignment.CenterVertically) {
        PuckSweep()
        Spacer(Modifier.width(12.dp))
        Text(text, color = Muted, style = Type.Body)
    }
}

/** Something went wrong: a pixel warning, what happened, and Retry when there's something to retry. */
@Composable
fun PixelError(text: String, onRetry: (() -> Unit)? = null, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(16.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Box(Modifier.padding(top = 3.dp)) { PixelIcon("alert", Warn, 14.dp) }
            Spacer(Modifier.width(10.dp))
            Text(text, color = Warn, style = Type.Body)
        }
        if (onRetry != null) {
            Spacer(Modifier.height(12.dp))
            PixelButton("Retry", onRetry, icon = "refresh")
        }
    }
}
