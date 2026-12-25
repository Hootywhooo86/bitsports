package com.bit128.bitsports.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bit128.bitsports.sports.SportIcon
import kotlinx.coroutines.delay

// The 128-pixel kit: everything here is drawn cell by cell on a grid, never scaled
// bitmaps, so it stays crisp at any size. Colour still only ever means data.

/** A 5x7 LED font. Lowercase is drawn as uppercase; unknown characters are blank. */
object PixelFont {
    const val W = 5
    const val H = 7

    private val GLYPHS: Map<Char, Array<String>> = mapOf(
        '0' to arrayOf(".###.", "#...#", "#..##", "#.#.#", "##..#", "#...#", ".###."),
        '1' to arrayOf("..#..", ".##..", "..#..", "..#..", "..#..", "..#..", ".###."),
        '2' to arrayOf(".###.", "#...#", "....#", "...#.", "..#..", ".#...", "#####"),
        '3' to arrayOf("####.", "....#", "....#", ".###.", "....#", "....#", "####."),
        '4' to arrayOf("...#.", "..##.", ".#.#.", "#..#.", "#####", "...#.", "...#."),
        '5' to arrayOf("#####", "#....", "####.", "....#", "....#", "#...#", ".###."),
        '6' to arrayOf(".###.", "#....", "#....", "####.", "#...#", "#...#", ".###."),
        '7' to arrayOf("#####", "....#", "...#.", "..#..", ".#...", ".#...", ".#..."),
        '8' to arrayOf(".###.", "#...#", "#...#", ".###.", "#...#", "#...#", ".###."),
        '9' to arrayOf(".###.", "#...#", "#...#", ".####", "....#", "....#", ".###."),
        'A' to arrayOf(".###.", "#...#", "#...#", "#####", "#...#", "#...#", "#...#"),
        'B' to arrayOf("####.", "#...#", "#...#", "####.", "#...#", "#...#", "####."),
        'C' to arrayOf(".###.", "#...#", "#....", "#....", "#....", "#...#", ".###."),
        'D' to arrayOf("####.", "#...#", "#...#", "#...#", "#...#", "#...#", "####."),
        'E' to arrayOf("#####", "#....", "#....", "####.", "#....", "#....", "#####"),
        'F' to arrayOf("#####", "#....", "#....", "####.", "#....", "#....", "#...."),
        'G' to arrayOf(".###.", "#...#", "#....", "#.###", "#...#", "#...#", ".####"),
        'H' to arrayOf("#...#", "#...#", "#...#", "#####", "#...#", "#...#", "#...#"),
        'I' to arrayOf(".###.", "..#..", "..#..", "..#..", "..#..", "..#..", ".###."),
        'J' to arrayOf("..###", "...#.", "...#.", "...#.", "...#.", "#..#.", ".##.."),
        'K' to arrayOf("#...#", "#..#.", "#.#..", "##...", "#.#..", "#..#.", "#...#"),
        'L' to arrayOf("#....", "#....", "#....", "#....", "#....", "#....", "#####"),
        'M' to arrayOf("#...#", "##.##", "#.#.#", "#.#.#", "#...#", "#...#", "#...#"),
        'N' to arrayOf("#...#", "#...#", "##..#", "#.#.#", "#..##", "#...#", "#...#"),
        'O' to arrayOf(".###.", "#...#", "#...#", "#...#", "#...#", "#...#", ".###."),
        'P' to arrayOf("####.", "#...#", "#...#", "####.", "#....", "#....", "#...."),
        'Q' to arrayOf(".###.", "#...#", "#...#", "#...#", "#.#.#", "#..#.", ".##.#"),
        'R' to arrayOf("####.", "#...#", "#...#", "####.", "#.#..", "#..#.", "#...#"),
        'S' to arrayOf(".####", "#....", "#....", ".###.", "....#", "....#", "####."),
        'T' to arrayOf("#####", "..#..", "..#..", "..#..", "..#..", "..#..", "..#.."),
        'U' to arrayOf("#...#", "#...#", "#...#", "#...#", "#...#", "#...#", ".###."),
        'V' to arrayOf("#...#", "#...#", "#...#", "#...#", "#...#", ".#.#.", "..#.."),
        'W' to arrayOf("#...#", "#...#", "#...#", "#.#.#", "#.#.#", "#.#.#", ".#.#."),
        'X' to arrayOf("#...#", "#...#", ".#.#.", "..#..", ".#.#.", "#...#", "#...#"),
        'Y' to arrayOf("#...#", "#...#", ".#.#.", "..#..", "..#..", "..#..", "..#.."),
        'Z' to arrayOf("#####", "....#", "...#.", "..#..", ".#...", "#....", "#####"),
        ':' to arrayOf(".....", "..#..", "..#..", ".....", "..#..", "..#..", "....."),
        '-' to arrayOf(".....", ".....", ".....", ".###.", ".....", ".....", "....."),
        '.' to arrayOf(".....", ".....", ".....", ".....", ".....", ".##..", ".##.."),
        '/' to arrayOf("....#", "...#.", "...#.", "..#..", ".#...", ".#...", "#...."),
        '+' to arrayOf(".....", "..#..", "..#..", "#####", "..#..", "..#..", "....."),
        '!' to arrayOf("..#..", "..#..", "..#..", "..#..", "..#..", ".....", "..#.."),
        '@' to arrayOf(".###.", "#...#", "#.###", "#.#.#", "#.###", "#....", ".###."),
        '\'' to arrayOf("..#..", "..#..", ".....", ".....", ".....", ".....", "....."),
        '&' to arrayOf(".##..", "#..#.", "#.#..", ".#...", "#.#.#", "#..#.", ".##.#"),
        '*' to arrayOf("..#..", "..#..", "#####", ".###.", ".###.", "##.##", "#...#"),
        '#' to arrayOf(".#.#.", ".#.#.", "#####", ".#.#.", "#####", ".#.#.", ".#.#."),
        '(' to arrayOf("...#.", "..#..", ".#...", ".#...", ".#...", "..#..", "...#."),
        ')' to arrayOf(".#...", "..#..", "...#.", "...#.", "...#.", "..#..", ".#..."),
        ',' to arrayOf(".....", ".....", ".....", ".....", ".##..", "..#..", ".#..."),
        '%' to arrayOf("##..#", "##.#.", "...#.", "..#..", ".#...", ".#.##", "#..##"),
    )

    fun glyph(c: Char): Array<String>? = GLYPHS[c.uppercaseChar()]

    /** Text the board can show: accents dropped ("Montréal" → "MONTREAL"), anything else unknown blanked. */
    fun clean(s: String): String = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "").uppercase()
        .map { if (it == ' ' || glyph(it) != null) it else ' ' }.joinToString("")
        .replace(Regex(" +"), " ").trim()

    /** How many characters fit in [cols] at [scale]. */
    fun fits(cols: Int, scale: Int = 1) = (cols / scale + 1) / (W + 1)

    /** Width in cells at [scale], with one blank column between characters. */
    fun width(text: String, scale: Int = 1) = if (text.isEmpty()) 0 else (text.length * (W + 1) - 1) * scale

    /** Calls [on] for every lit cell of [text] drawn with its top-left at (x, y). */
    inline fun cells(text: String, x: Int, y: Int, scale: Int = 1, on: (Int, Int) -> Unit) {
        text.forEachIndexed { i, ch ->
            val g = glyph(ch) ?: return@forEachIndexed
            val ox = x + i * (W + 1) * scale
            for (row in 0 until H) for (col in 0 until W) {
                if (g[row][col] == '#') {
                    for (sy in 0 until scale) for (sx in 0 until scale) on(ox + col * scale + sx, y + row * scale + sy)
                }
            }
        }
    }
}

/** 3x5 digits for jersey numbers on the on-ice rink. */
object MicroFont {
    private val DIGITS = arrayOf(
        arrayOf("###", "#.#", "#.#", "#.#", "###"), arrayOf(".#.", "##.", ".#.", ".#.", "###"),
        arrayOf("###", "..#", "###", "#..", "###"), arrayOf("###", "..#", "###", "..#", "###"),
        arrayOf("#.#", "#.#", "###", "..#", "..#"), arrayOf("###", "#..", "###", "..#", "###"),
        arrayOf("###", "#..", "###", "#.#", "###"), arrayOf("###", "..#", "..#", ".#.", ".#."),
        arrayOf("###", "#.#", "###", "#.#", "###"), arrayOf("###", "#.#", "###", "..#", "###"),
    )

    inline fun cells(number: String, x: Int, y: Int, on: (Int, Int) -> Unit) {
        number.forEachIndexed { i, ch ->
            val d = ch.digitToIntOrNull() ?: return@forEachIndexed
            val g = digit(d)
            for (row in 0 until 5) for (col in 0 until 3) if (g[row][col] == '#') on(x + i * 4 + col, y + row)
        }
    }

    fun digit(d: Int) = DIGITS[d]
}

/** A team colour that actually shows up as lit LEDs on black: the brighter of the two, or white. */
fun ledColor(c1: Color, c2: Color): Color {
    val c = if (c1.luminance() >= c2.luminance()) c1 else c2
    return if (c.luminance() < 0.08f) Color.White else c
}

/** Something to light on an LED board. */
sealed class Led {
    data class Text(val text: String, val x: Int, val y: Int, val color: Color, val scale: Int = 1) : Led()
    data class Fill(val x: Int, val y: Int, val w: Int, val h: Int, val color: Color) : Led()
    data class Sprite(val art: Array<String>, val x: Int, val y: Int, val palette: Map<Char, Color>) : Led()
}

fun ledGrid(cols: Int, rows: Int, items: List<Led>): LedGrid = LedGrid(cols, rows).apply {
    items.forEach { item ->
        when (item) {
            is Led.Fill -> fill(item.x, item.y, item.w, item.h, item.color.toArgb())
            is Led.Text -> text(item.text, item.x, item.y, item.color.toArgb(), item.scale)
            is Led.Sprite -> sprite(item.art, item.x, item.y, item.palette.mapValues { it.value.toArgb() })
        }
    }
}

/**
 * A board of [cols] x [rows] LEDs filling the width, drawn as smooth pixel art (fine text, the
 * fine rink) on a dark panel. On first show the lights sweep on left to right.
 */
@Composable
fun LedBoard(cols: Int, rows: Int, items: List<Led>, modifier: Modifier = Modifier, unlit: Color = Color(0xFF161616)) {
    val grid = remember(items, cols, rows) { ledGrid(cols, rows, items) }
    LedBoard(grid, modifier, unlit)
}

@Composable
fun LedBoard(grid: LedGrid, modifier: Modifier = Modifier, unlit: Color = Color(0xFF161616)) {
    // Previews and screenshots don't run animations, so there the lights start on.
    val still = LocalInspectionMode.current
    val sweep = remember { Animatable(if (still) 1f else 0f) }
    LaunchedEffect(Unit) { sweep.animateTo(1f, tween(650, easing = LinearEasing)) }
    // Smooth pixel art on a dark panel; [unlit] tints the panel (house lights, warm-up).
    PixelImage(grid, modifier.fillMaxWidth().aspectRatio(grid.cols.toFloat() / grid.rows), unlit.toArgb(), sweep.value)
}

/** The jumbotron, animated: the Zamboni drives, the power play drains, the clock beats in a close finish. */
@Composable
fun HockeyLedBoard(input: HockeyBoard.Input, modifier: Modifier = Modifier, warmUp: Boolean = false) {
    val animated = input.animated || warmUp
    var frame by remember { mutableIntStateOf(0) }
    if (animated) LaunchedEffect(Unit) { while (true) { delay(if (warmUp && frame < WarmUp.FRAMES) 70 else 120); frame++ } }
    // Game day: the bulbs come on one by one the first time you see the board.
    val grid = remember(input, frame) { HockeyBoard.build(input, frame).let { if (warmUp) WarmUp.mask(it, frame) else it } }
    LedBoard(grid, modifier)
}

/** Centred x for [text] on a board [cols] wide. */
fun centerX(text: String, cols: Int, scale: Int = 1) = (cols - PixelFont.width(text, scale)) / 2

// ---------- icons ----------

private val ICONS: Map<String, Array<String>> = mapOf(
    "home" to arrayOf(
        "....#....", "...###...", "..#####..", ".#######.", "#########",
        ".##...##.", ".##.#.##.", ".##.#.##.", ".#######.",
    ),
    "sports" to arrayOf(
        "#.#####.#", "#.#####.#", ".#######.", "..#####..", "...###...",
        "....#....", "....#....", "...###...", "..#####..",
    ),
    "settings" to arrayOf(
        "...#.#...", ".#######.", ".##...##.", "##.....##", ".#..#..#.",
        "##.....##", ".##...##.", ".#######.", "...#.#...",
    ),
    "fantasy" to arrayOf(
        "#.......#", "##.###.##", ".#######.", ".##.#.##.", ".#######.",
        "..#####..", "...###...", "...###...", "..#####..",
    ),
    "ticket" to arrayOf(
        ".........", "#########", "#.....#.#", "..###..#.", "..###..#.",
        "..###..#.", "#.....#.#", "#########", ".........",
    ),
    "puck" to arrayOf(
        ".........", ".........", "..#####..", ".#######.", "#########",
        "#.......#", ".#######.", "..#####..", ".........",
    ),
    "football" to arrayOf(
        ".........", "...###...", ".#######.", "##.#.#.##", "#.#####.#",
        "##.#.#.##", ".#######.", "...###...", ".........",
    ),
    "basketball" to arrayOf(
        "..#####..", ".##.#.##.", "#.#.#.#.#", "#..###..#", "#########",
        "#..###..#", "#.#.#.#.#", ".##.#.##.", "..#####..",
    ),
    "baseball" to arrayOf(
        "..#####..", ".#.....#.", "#.#...#.#", "#.#...#.#", "#..#.#..#",
        "#.#...#.#", "#.#...#.#", ".#.....#.", "..#####..",
    ),
    "soccer" to arrayOf(
        "..#####..", ".#..#..#.", "#..###..#", "#.#####.#", "####.####",
        "#.#...#.#", "#.......#", ".#.###.#.", "..#####..",
    ),
    "play" to arrayOf(
        ".........", ".##......", ".####....", ".######..", ".#######.",
        ".######..", ".####....", ".##......", ".........",
    ),
    "pause" to arrayOf(
        ".........", ".###.###.", ".###.###.", ".###.###.", ".###.###.",
        ".###.###.", ".###.###.", ".###.###.", ".........",
    ),
    "stop" to arrayOf(
        ".........", ".#######.", ".#######.", ".#######.", ".#######.",
        ".#######.", ".#######.", ".#######.", ".........",
    ),
    "close" to arrayOf(
        "##.....##", "###...###", ".###.###.", "..#####..", "...###...",
        "..#####..", ".###.###.", "###...###", "##.....##",
    ),
    "chevron-left" to arrayOf(
        ".....##..", "....###..", "...###...", "..###....", ".###.....",
        "..###....", "...###...", "....###..", ".....##..",
    ),
    "chevron-right" to arrayOf(
        "..##.....", "..###....", "...###...", "....###..", ".....###.",
        "....###..", "...###...", "..###....", "..##.....",
    ),
    "radio" to arrayOf(
        "........#", "......##.", "....##...", "#########", "#.#.#...#",
        "##.#..#.#", "#.#.#...#", "#########", ".#.....#.",
    ),
    "speaker" to arrayOf(
        "...#.....", "..##..#..", "####...#.", "####.#.#.", "####.#.#.",
        "####...#.", "..##..#..", "...#.....", ".........",
    ),
    "refresh" to arrayOf(
        "...###.#.", ".##...##.", ".#...###.", "#........", "#.......#",
        "#.......#", ".#.....#.", ".##...##.", "...###...",
    ),
    "tv" to arrayOf(
        "..#...#..", "...#.#...", "....#....", "#########", "#.......#",
        "#.......#", "#.......#", "#########", ".#.....#.",
    ),
    "out" to arrayOf(
        "...#####.", "......##.", ".....#.#.", "....#..#.", "...#...#.",
        "..#......", ".#.......", "#........", ".........",
    ),
    "check" to arrayOf(
        ".........", "........#", ".......##", "......##.", "#....##..",
        "##..##...", ".####....", "..##.....", ".........",
    ),
    "star" to arrayOf(
        "....#....", "....#....", "...###...", "#########", ".#######.",
        "..#####..", "..##.##..", ".##...##.", ".#.....#.",
    ),
    "alert" to arrayOf(
        "....#....", "...###...", "...#.#...", "..##.##..", "..##.##..",
        ".###.###.", ".#######.", "####.####", "#########",
    ),
    "plus" to arrayOf(
        ".........", "....#....", "....#....", "....#....", ".#######.",
        "....#....", "....#....", "....#....", ".........",
    ),
)

fun sportIconName(i: SportIcon) = when (i) {
    SportIcon.PUCK -> "puck"
    SportIcon.FOOTBALL -> "football"
    SportIcon.BASKETBALL -> "basketball"
    SportIcon.BASEBALL -> "baseball"
    SportIcon.SOCCER -> "soccer"
}

/**
 * A pixel icon from [ICONS]. Each cell is a whole number of screen pixels (never a fraction, so
 * no blur and no overlapping seams); whatever is left over is split evenly around the icon.
 */
@Composable
fun PixelIcon(name: String, color: Color, size: Dp = 18.dp) {
    val rows = ICONS[name] ?: return
    Canvas(Modifier.size(size)) {
        val cols = rows[0].length
        val cell = (minOf(this.size.width / cols, this.size.height / rows.size)).toInt().coerceAtLeast(1).toFloat()
        val ox = ((this.size.width - cell * cols) / 2).toInt().toFloat()
        val oy = ((this.size.height - cell * rows.size) / 2).toInt().toFloat()
        rows.forEachIndexed { y, row ->
            row.forEachIndexed { x, ch ->
                if (ch == '#') drawRect(color, Offset(ox + x * cell, oy + y * cell), Size(cell, cell))
            }
        }
    }
}

// ---------- team marks ----------

private val JERSEY = arrayOf(
    "..aa....aa..",
    ".aaaabbaaaa.",
    "aaaaabbaaaaa",
    "aaaaaaaaaaaa",
    "bbaaaaaaaabb",
    "aaaaaaaaaaaa",
    "..aaaaaaaa..",
    "..aaaaaaaa..",
    "..bbbbbbbb..",
    "..aaaaaaaa..",
    "..aaaaaaaa..",
    "..aaaaaaaa..",
)

/** A 12x12 pixel jersey in the team's two colours: the big team mark. */
@Composable
fun PixelJersey(c1: Color, c2: Color, size: Dp) {
    Canvas(Modifier.size(size)) {
        val cell = this.size.width / 12
        drawJersey(c1, c2, 0f, 0f, cell)
    }
}

/**
 * A team colour that shows on the black ground. Navy is brightened but stays navy (Oilers, Canucks,
 * Cowboys); a true black or charcoal becomes dark grey.
 */
fun clothColor(c: Color): Color {
    if (c.luminance() >= 0.03f) return c
    val top = maxOf(c.red, c.green, c.blue)
    if (top - minOf(c.red, c.green, c.blue) < 0.08f) return Color(0xFF2A2A2A)
    val k = 0.52f / top
    return Color(c.red * k, c.green * k, c.blue * k)
}

fun DrawScope.drawJersey(c1: Color, c2: Color, x: Float, y: Float, cell: Float) {
    val body = clothColor(c1)
    JERSEY.forEachIndexed { row, line ->
        line.forEachIndexed { col, ch ->
            val c = when (ch) { 'a' -> body; 'b' -> c2; else -> null }
            if (c != null) drawRect(c, Offset(x + col * cell, y + row * cell), Size(cell + 0.5f, cell + 0.5f))
        }
    }
}

// ---------- data bits ----------

/**
 * A head-to-head stat as a row of [blocks] pixel blocks: the away share from the left in the away
 * colour, the rest in the home colour.
 */
@Composable
fun PixelSplitBar(awayShare: Float, away: Color, home: Color, blocks: Int = 24) {
    val awayBlocks = (awayShare.coerceIn(0f, 1f) * blocks).let { kotlin.math.round(it).toInt() }
    Canvas(Modifier.fillMaxWidth().height(8.dp)) {
        val gap = 2f
        val w = (size.width - gap * (blocks - 1)) / blocks
        for (i in 0 until blocks) {
            drawRect(if (i < awayBlocks) away else home, Offset(i * (w + gap), 0f), Size(w, size.height))
        }
    }
}

/** Last-ten results as pixel blocks: a win is a full block, an OT loss half, a loss an outline. */
@Composable
fun ResultStrip(results: List<String>, color: Color, cell: Dp = 10.dp) {
    Row {
        results.forEach { r ->
            Canvas(Modifier.size(cell + 3.dp, cell)) {
                val s = cell.toPx()
                when (r) {
                    "W", "OTW", "SOW" -> drawRect(color, Offset.Zero, Size(s, s))
                    "OTL", "SOL", "OT" -> {
                        drawRect(color.copy(alpha = 0.35f), Offset.Zero, Size(s, s))
                        drawRect(color, Offset.Zero, Size(s, s / 2))
                    }
                    else -> drawRect(color.copy(alpha = 0.25f), Offset.Zero, Size(s, s))
                }
            }
        }
    }
}
