package com.bit128.bitsports

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bit128.bitsports.ui.PixelJersey
import com.bit128.bitsports.ui.PixelShape
import com.bit128.bitsports.ui.PixelToggle
import com.bit128.bitsports.ui.pixelPanel
import kotlin.math.roundToInt

// 128bit family tokens — same as 128bitfit/prototype/app-shell.html and index.html.
// Monochrome chrome; colour only ever means data (team crests, LIVE).
internal val Ground = Color(0xFF000000)
internal val Card = Color(0xFF0D0D0D)
internal val Card2 = Color(0xFF171717)
internal val Card3 = Color(0xFF212121)
internal val Line = Color(0xFF242424)
internal val Line2 = Color(0xFF3A3A3A)
internal val TextInk = Color(0xFFFFFFFF)
internal val Muted = Color(0xFF8C8C8C)
internal val Dim = Color(0xFF6B6B6B)
internal val Live = Color(0xFFFF4D6D)
internal val Warn = Color(0xFFFFD95E)

// The light and shade steps of the pixel bevel: every raised control has a 1px highlight on its
// top and left edges, a 1px shade on its bottom and right, and a hard drop shadow under it.
/** The 1px highlight along the top/left of a raised grey control or card. */
internal val Hi = Color(0xFF2C2C2C)
/** The brighter highlight on a raised button face. */
internal val Hi2 = Color(0xFF4E4E4E)
/** The 1px shade along the bottom/right inside a raised control. */
internal val Shade = Color(0xFF0A0A0A)
/** The hard 2px drop shadow under a raised control. */
internal val DropShadow = Color(0xFF000000)
/** A pressed or selected face, one step up from [Card3]. */
internal val Card4 = Color(0xFF2A2A2A)
/** Dashed pixel rules between rows. */
internal val Rule = Color(0xFF2A2A2A)
/** Unlit blocks in bars and meters. */
internal val Unlit = Color(0xFF1E1E1E)
/** Smoked glass behind controls and bugs laid over video. */
internal val Glass = Color(0xCC1C1C1C)
internal val Scrim = Color(0xCC000000)
/** Passing checks and FREE / STARTS tags. */
internal val Good = Color(0xFF5EF2B0)
internal val Free = Color(0xFF7ED957)
/** A point-streak flame. */
internal val Flame = Color(0xFFFFB020)

/** One step lighter, for the highlight of a coloured face. */
internal fun Color.lighter(f: Float = 0.35f) = lerp(this, Color.White, f)
/** One step darker, for the shade and border of a coloured face. */
internal fun Color.darker(f: Float = 0.35f) = lerp(this, Color.Black, f)
/** Black or white, whichever reads on this colour. */
internal fun Color.ink() = if (luminance() > 0.45f) Color.Black else Color.White

/** Silkscreen: the old pixel face, kept for the few places that still want it. */
internal val Pixel = FontFamily(
    Font(R.font.silkscreen_regular, FontWeight.Normal),
    Font(R.font.silkscreen_bold, FontWeight.Bold),
)

/** Pixelify Sans: the smooth pixel face for body and UI text. */
internal val Pixelify = FontFamily(
    Font(R.font.pixelify_sans, FontWeight.Normal),
    Font(R.font.pixelify_sans_bold, FontWeight.Bold),
)

/** Jersey 10: the sporty pixel face for scores, numbers and headlines. */
internal val Jersey = FontFamily(Font(R.font.jersey10, FontWeight.Normal))

/**
 * The type scale. Every bit of text in the app is one of these, so sizes stay few and consistent:
 * Jersey 10 for anything that's a number or a shout, Pixelify Sans for everything you read.
 */
internal object Type {
    /** Hero numbers and the wordmark. */
    val Display = TextStyle(fontFamily = Jersey, fontSize = 52.sp, letterSpacing = 1.sp)
    /** Scores, points and stat numbers. Callers set the size to suit the row. */
    val Score = TextStyle(fontFamily = Jersey, fontSize = 24.sp)
    /** Section and screen headlines. */
    val Headline = TextStyle(fontFamily = Jersey, fontSize = 20.sp, letterSpacing = 1.sp)
    /** Names and row titles. */
    val Title = TextStyle(fontFamily = Pixelify, fontWeight = FontWeight.Bold, fontSize = 16.sp, lineHeight = 20.sp)
    /** Reading text. */
    val Body = TextStyle(fontFamily = Pixelify, fontSize = 14.sp, lineHeight = 20.sp)
    /** Secondary lines under a title. */
    val BodySmall = TextStyle(fontFamily = Pixelify, fontSize = 13.sp, lineHeight = 18.sp)
    /** Notes, sources and fine print. */
    val Caption = TextStyle(fontFamily = Pixelify, fontSize = 12.sp, lineHeight = 16.sp)
    /** Small caps tags: LIVE, P1, PTS. */
    val Label = TextStyle(fontFamily = Pixelify, fontSize = 11.sp, letterSpacing = 1.sp)
}

/** Jersey 10 sits smaller on its em than the old face; scale a Silkscreen-era size to match it. */
internal fun scoreSize(old: Float): TextUnit = (old * 1.3f).roundToInt().sp

internal val LocalUi = staticCompositionLocalOf { UiPrefs() }

/** Cards and chips: square corners with a one-pixel step cut out of each. */
internal val CardShape = PixelShape(steps = 2)

@Composable
internal fun Heading(text: String, size: TextUnit = 20.sp, color: Color = TextInk) {
    // "Plain" headings still stay pixel: Pixelify Sans instead of Jersey's sporty caps.
    val plain = LocalUi.current.plainHeadings
    if (plain) {
        Text(text, color = color, style = Type.Title, fontSize = (size.value * 0.8f).roundToInt().sp)
    } else {
        Text(text, color = color, style = Type.Headline, fontSize = size)
    }
}

@Composable
internal fun Label(text: String, color: Color = Muted) {
    val plain = LocalUi.current.plainHeadings
    Text(text, color = color, style = Type.Label, letterSpacing = if (plain) 0.5.sp else 1.sp)
}

@Composable
internal fun SectionHead(title: String, note: String, noteColor: Color = Muted) {
    Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Heading(title)
        Spacer(Modifier.width(12.dp))
        Text(note, color = noteColor, style = Type.Caption, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
    }
}

@Composable
internal fun CardBox(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.fillMaxWidth().clip(CardShape).pixelPanel(face = Card, border = Line, hi = Hi, steps = 2),
        content = content,
    )
}

private val GOAL_LIGHT = arrayOf(
    "............yy............",
    "............yy............",
    "....yy......yy.......yy...",
    ".....yy.....yy......yy....",
    "......yy...........yy.....",
    "..........................",
    "..........rrrrrr..........",
    "........rrrrrrrrrr........",
    ".......rrwwrrrrrrrr.......",
    ".......rwwrrrrrrrdd.......",
    "yyyy..rrwwrrrrrrrddd..yyyy",
    "yyyy..rrwwrrrrrrrddd..yyyy",
    "......rrwwrrrrrrrddd......",
    "......rrwwrrrrrrrddd......",
    "......rrrrrrrrrrrddd......",
    "......rrrrrrrrrrrddd......",
    "......rrrrrrrrrrrddd......",
    "....wwwwwwwwwwwwwwwwww....",
    "....wwwwwwwwwwwwwwwwww....",
    ".....gggggggggggggggg.....",
    ".....gggggggggggggggg.....",
    ".....kkkkkkkkkkkkkkkk.....",
)

/** The GoalPix mark: a pixel goal light. [rays] off leaves just the lamp, for flashing. */
@Composable
internal fun GoalLightMark(rays: Boolean = true, cell: Dp = 1.2.dp) {
    Canvas(Modifier.size(cell * GOAL_LIGHT[0].length, cell * GOAL_LIGHT.size)) {
        val c = cell.toPx().roundToInt().coerceAtLeast(1).toFloat()
        GOAL_LIGHT.forEachIndexed { y, row ->
            row.forEachIndexed { x, ch ->
                val color = when (ch) {
                    'y' -> Color(0xFFFFD23F).takeIf { rays }
                    'r' -> Color(0xFFFF2E3E)
                    'd' -> Color(0xFFA3142A)
                    'w' -> Color.White
                    'g' -> Color(0xFF8FA3B8)
                    'k' -> Color(0xFF5B6B80)
                    else -> null
                }
                if (color != null) drawRect(color, topLeft = Offset(x * c, y * c), size = Size(c, c))
            }
        }
    }
}

@Composable
internal fun Crest(name: String, size: Dp) = Crest(teamColors(name), size)

private val SHIELD = arrayOf(
    ".aaaabb.",
    "aaaabbbb",
    "aaaabbbb",
    "aaaabbbb",
    "aaaabbbb",
    ".aaabbb.",
    "..aabb..",
    "...ab...",
)

/**
 * A team's mark in its two colours: the pixel jersey when there's room for it, a little
 * two-tone pixel shield when there isn't. Cells are whole screen pixels so it never blurs.
 */
@Composable
internal fun Crest(colors: Pair<Color, Color>, size: Dp) {
    if (size >= 20.dp) {
        PixelJersey(colors.first, colors.second, size)
        return
    }
    // A near-black primary would vanish on the black ground, so it's drawn dark grey instead.
    val a = com.bit128.bitsports.ui.clothColor(colors.first)
    val b = com.bit128.bitsports.ui.clothColor(colors.second)
    Canvas(Modifier.size(size)) {
        val n = SHIELD.size
        val cell = (this.size.minDimension / n).toInt().coerceAtLeast(1).toFloat()
        val ox = ((this.size.width - cell * n) / 2).toInt().toFloat()
        val oy = ((this.size.height - cell * n) / 2).toInt().toFloat()
        SHIELD.forEachIndexed { y, row ->
            row.forEachIndexed { x, ch ->
                val c = when (ch) { 'a' -> a; 'b' -> b; else -> null } ?: return@forEachIndexed
                drawRect(c, Offset(ox + x * cell, oy + y * cell), Size(cell, cell))
            }
        }
    }
}

/**
 * A row of options, one lit. The track is a sunken pixel panel; the selected option is a raised
 * block with a highlight on top and a hard shadow under it.
 */
@Composable
internal fun Segmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Row(
        Modifier.fillMaxWidth().pixelPanel(face = Ground, border = Line, steps = 2).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        options.forEachIndexed { i, label ->
            val on = i == selected
            Box(
                Modifier
                    .weight(1f)
                    .height(38.dp)
                    .clip(PixelShape(1))
                    .then(if (on) Modifier.pixelPanel(face = Card3, border = Line2, hi = Hi2, shade = Shade, steps = 1) else Modifier)
                    .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Tab) { onSelect(i) },
                contentAlignment = Alignment.Center,
            ) {
                Text(label, color = if (on) TextInk else Muted, style = Type.Body, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal, maxLines = 1)
            }
        }
    }
}

@Composable
internal fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = TextInk, style = Type.Body, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(12.dp))
        PixelToggle(checked = checked, onChange = onChange)
    }
}
