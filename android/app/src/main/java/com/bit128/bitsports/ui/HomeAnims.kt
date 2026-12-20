package com.bit128.bitsports.ui

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.bit128.bitsports.nhl.StandingRow
import kotlinx.coroutines.delay
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import kotlin.math.roundToInt

/** The time, ticking every [ms] while on screen (for a countdown that counts every second). */
@Composable
fun rememberTicker(ms: Long, enabled: Boolean = true): Instant {
    var now by remember { mutableStateOf(Instant.now()) }
    if (enabled) LaunchedEffect(ms) { while (true) { now = Instant.now(); delay(ms) } }
    return now
}

/**
 * Game day: the board's bulbs come on one at a time, like an arena warming up, over [frames]
 * frames. Each bulb has its own moment, so it sparkles on rather than wiping.
 */
object WarmUp {
    const val FRAMES = 20
    fun mask(grid: LedGrid, frame: Int): LedGrid {
        if (frame >= FRAMES) return grid
        val out = LedGrid(grid.cols, grid.rows)
        val t = frame.toFloat() / FRAMES
        for (y in 0 until grid.rows) for (x in 0 until grid.cols) {
            val v = grid[x, y]
            if (v != 0 && PixelArt.rand(x * 131 + y * 7) < t) out.cells[y * grid.cols + x] = v
        }
        return out
    }
}

/**
 * How far each team has moved in its division since the standings of an earlier day: +2 means up
 * two places. Kept in the app's own storage, a snapshot per day.
 */
object RankMoves {
    fun update(context: Context, rows: List<StandingRow>, today: LocalDate = LocalDate.now()): Map<String, Int> {
        val p = context.applicationContext.getSharedPreferences("bitsports.ranks", Context.MODE_PRIVATE)
        val now = rows.associate { it.abbrev to it.divisionRank }
        val curDay = p.getString("day", null)
        val cur = p.getString("cur", null)?.let(::decode).orEmpty()
        val prev = if (curDay != null && curDay != today.toString()) cur else p.getString("prev", null)?.let(::decode).orEmpty()
        p.edit().putString("day", today.toString()).putString("cur", encode(now)).putString("prev", encode(prev)).apply()
        return moves(prev, now)
    }

    /** Pure: positive is up. */
    fun moves(prev: Map<String, Int>, now: Map<String, Int>): Map<String, Int> =
        now.mapNotNull { (k, r) -> prev[k]?.let { k to (it - r) } }.filter { it.second != 0 }.toMap()

    private fun encode(m: Map<String, Int>) = JSONObject(m as Map<*, *>).toString()
    private fun decode(s: String): Map<String, Int> = runCatching {
        val o = JSONObject(s); o.keys().asSequence().associateWith { o.getInt(it) }
    }.getOrDefault(emptyMap())
}

object Arrows {
    private const val UP = 0xFF7ED957.toInt()
    private const val DOWN = 0xFFFF4D6D.toInt()

    /** A rank arrow, 7 x 12: it shoots in from below (or above) with a fading trail, then holds. */
    fun arrow(move: Int, frame: Int): LedGrid {
        val g = LedGrid(7, 12)
        val up = move > 0
        val c = if (up) UP else DOWN
        val travel = (6 - frame).coerceAtLeast(0)
        val y0 = if (up) 1 + travel else 1 - travel
        val head = if (up) arrayOf("...#...", "..###..", ".#####.", "#######") else arrayOf("#######", ".#####.", "..###..", "...#...")
        val shaft = 4
        g.shape()
        if (up) {
            head.forEachIndexed { r, row -> row.forEachIndexed { x, ch -> if (ch == '#') g.put(x, y0 + r, c) } }
            for (r in 0 until shaft) { g.put(3, y0 + 4 + r, c); g.put(2, y0 + 4 + r, c) }
            for (k in 1..travel) g.put(3, y0 + 4 + shaft + k, HeatMap.blend(0xFF000000.toInt(), c, 1f - k / 7f))
        } else {
            for (r in 0 until shaft) { g.put(3, y0 + r, c); g.put(2, y0 + r, c) }
            head.forEachIndexed { r, row -> row.forEachIndexed { x, ch -> if (ch == '#') g.put(x, y0 + shaft + r, c) } }
            for (k in 1..travel) g.put(3, y0 - k, HeatMap.blend(0xFF000000.toInt(), c, 1f - k / 7f))
        }
        return g
    }
}

/** The arrow next to a team that moved in the standings, animating in once. */
@Composable
fun RankArrow(move: Int) {
    val frame = rememberPixelFrame(PixelClock.FAST, limit = 8, keys = arrayOf(move))
    val g = remember(move, frame) { Arrows.arrow(move, frame) }
    Box(Modifier.size(width = 9.dp, height = 15.dp)) { PixelGrid(g) }
}

/**
 * Pull to refresh as a slapshot, 128 x 16: pulling winds the stick back ([progress] 0..1), and
 * letting go fires the puck across the board, looping while the refresh runs.
 */
object Slapshot {
    const val COLS = 128
    const val ROWS = 16
    /** How many stick positions the wind-up has; pull progress snaps to these. */
    const val STEPS = 12

    /** Pull progress (0..1, or more while overscrolling) as a wind-up step, 0..[STEPS]. */
    fun quantise(progress: Float): Int = (progress.coerceIn(0f, 1f) * STEPS).toInt()

    fun build(progress: Float, firing: Boolean, frame: Int, ink: Int): LedGrid {
        val g = LedGrid(COLS, ROWS)
        g.fill(0, 15, COLS, 1, PixelArt.ICE_LINE)
        // The stick pivots at the hands (x 14, y 2): straight down at rest, wound back as you pull.
        val angle = if (firing) (if (frame % 12 < 2) 0.6 else -0.2) else Math.toRadians(-10.0 - 120.0 * progress.coerceIn(0f, 1f))
        g.shape()
        for (r in 0..12) {
            val x = 14 + (Math.sin(-angle) * r).roundToInt()
            val y = 2 + (Math.cos(angle) * r).roundToInt()
            g.put(x, y, PixelArt.STICK)
        }
        // The blade at the end.
        val bx = 14 + (Math.sin(-angle) * 12).roundToInt()
        val by = 2 + (Math.cos(angle) * 12).roundToInt()
        g.put(bx + 1, by, PixelArt.STICK); g.put(bx + 2, by, PixelArt.STICK)
        // Hands, in team colour.
        g.fill(13, 1, 3, 2, ink)
        val puckX = if (firing) 18 + (frame % 12) * 10 else 18
        g.fill(puckX, 13, 4, 2, HockeyBoard.WHITE)
        if (firing) for (k in 1..5) g.put(puckX - k * 3, 13 + (k % 2), HeatMap.blend(0xFF000000.toInt(), HockeyBoard.WHITE, 1f - k / 6f))
        return g
    }
}

/**
 * House lights: the arena's lighting by game state. It tints the board's unlit bulbs (the
 * ground every LED sits on) and how bright the crowd is: dim before puck drop, bright and cool
 * while the game is on, warm once it's final.
 */
enum class HouseLights(val unlit: Int, val crowd: Float, val warmth: Float) {
    /** Before puck drop, or nothing on: the bowl is dim. */
    DIM(0xFF0E0E0F.toInt(), 0.42f, 0f),
    /** The game is on: full lights. */
    LIVE(0xFF1B1E23.toInt(), 1f, 0f),
    /** After the final horn: the warm work lights. */
    FINAL(0xFF1F1912.toInt(), 0.7f, 0.35f);

    companion object {
        fun of(live: Boolean, over: Boolean) = when { live -> LIVE; over -> FINAL; else -> DIM }
    }
}

/** Pure colour helpers for the arena, so they don't lean on another board's internals. */
internal object ArenaInk {
    private const val WARM = 0xFFFFB066.toInt()

    fun mix(from: Int, to: Int, t: Float): Int {
        fun ch(v: Int, s: Int) = v shr s and 0xFF
        fun m(s: Int) = (ch(from, s) + (ch(to, s) - ch(from, s)) * t).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (m(16) shl 16) or (m(8) shl 8) or m(0)
    }

    /** [c] under [lights]: dimmed toward black and, after the final, warmed. */
    fun lit(c: Int, lights: HouseLights): Int {
        val warmed = if (lights.warmth > 0f) mix(c, WARM, lights.warmth * 0.4f) else c
        return mix(0xFF000000.toInt(), warmed, lights.crowd)
    }
}

/**
 * The crowd under the jumbotron, 128 x 8: two rows of fans in team colours and white. While
 * the game is on, camera flashes pop in the stands; every so often the crowd does the wave.
 * After the final, the seats thin out. Pure, so it's tested.
 */
object Crowd {
    const val COLS = 128
    const val ROWS = 8
    /** The wave goes round about once every [WAVE_EVERY] frames (at [PixelClock.SLOW], ~22 s). */
    const val WAVE_EVERY = 90
    private const val WAVE_WIDTH = 7

    private val SKINS = intArrayOf(0xFFE8B48A.toInt(), 0xFFC68B5E.toInt(), 0xFF8D5A3B.toInt(), 0xFFF2CDA8.toInt())
    private const val WHITE = 0xFFE6E6E6.toInt()
    private const val GREY = 0xFF5A5A5A.toInt()
    private const val FLASH = 0xFFFFFFFF.toInt()

    /** Where the wave's crest is on [frame], or null when it isn't going round. */
    fun waveAt(frame: Int): Int? {
        val f = frame % WAVE_EVERY
        val x = f * 4 - WAVE_WIDTH * 2
        return x.takeIf { it < COLS + WAVE_WIDTH * 2 }
    }

    fun build(frame: Int, ink: Int, lights: HouseLights): LedGrid {
        val g = LedGrid(COLS, ROWS)
        val crest = if (lights == HouseLights.DIM) null else waveAt(frame)
        // Back row first (heads at row 2), then the front row (heads at row 4) over it.
        for ((row, head, offset) in listOf(Triple(0, 2, 2), Triple(1, 4, 0))) {
            var x = offset
            var seat = 0
            while (x < COLS) {
                val seed = row * 977 + seat * 131
                seat++
                // After the final, about half the seats have emptied.
                if (lights == HouseLights.FINAL && PixelArt.rand(seed + 7) < 0.5f) { x += 4; continue }
                val r = PixelArt.rand(seed)
                val shirt = when { r < 0.5f -> ink; r < 0.72f -> WHITE; else -> GREY }
                val skin = SKINS[(PixelArt.rand(seed + 3) * SKINS.size).toInt().coerceIn(0, SKINS.size - 1)]
                // Standing for the wave: up to two rows, with arms in the air at the crest.
                val lift = crest?.let { c -> val d = kotlin.math.abs(x - c); when { d < 3 -> 2; d < WAVE_WIDTH -> 1; else -> 0 } } ?: 0
                val y = head - lift
                val flash = lights == HouseLights.LIVE && PixelArt.rand(seed * 31 + frame * 7919) < 0.012f
                g.shape()
                for (yy in y + 1 until ROWS) { g.put(x, yy, ArenaInk.lit(shirt, lights)); g.put(x + 1, yy, ArenaInk.lit(shirt, lights)) }
                g.put(x, y, if (flash) FLASH else ArenaInk.lit(skin, lights))
                g.put(x + 1, y, if (flash) FLASH else ArenaInk.lit(skin, lights))
                if (lift == 2) { g.put(x - 1, y - 1, ArenaInk.lit(skin, lights)); g.put(x + 2, y - 1, ArenaInk.lit(skin, lights)) }
                x += 4
            }
        }
        return g
    }
}

/**
 * A Zamboni pass across a board, for days with nothing on: it drives left to right along the
 * bottom rows behind whatever is lit (words, the puck), laying fresh ice that fades as it sets.
 * One pass takes [PASS] frames, then the board rests for [REST]. Pure, so it's tested.
 */
object ZamboniPass {
    const val REST = 60
    private const val BODY = 0xFFD9D9D9.toInt()
    private const val WINDOW = 0xFF7FD4FF.toInt()
    private const val TRIM = 0xFF4A4A4A.toInt()
    private const val TYRE = 0xFF2A2A2A.toInt()
    private const val FRESH = 0xFF2E5A78.toInt()

    fun pass(cols: Int) = cols + Sprites.ZAMBONI_W
    fun cycle(cols: Int) = pass(cols) + REST

    fun overlay(board: LedGrid, frame: Int): LedGrid {
        val cols = board.cols
        val f = frame % cycle(cols)
        val out = LedGrid(cols, board.rows)
        System.arraycopy(board.cells, 0, out.cells, 0, board.cells.size)
        val top = board.rows - Sprites.ZAMBONI.size
        val zx = f - Sprites.ZAMBONI_W
        // Fresh ice behind it, fading back to nothing over the rest.
        val fade = if (f < pass(cols)) 1f else 1f - (f - pass(cols)).toFloat() / REST
        // Once it has nearly set, the ice is gone (no almost-black bulbs left lit).
        val iceTo = if (fade < 0.1f) 0 else (zx + 2).coerceAtMost(cols)
        for (x in 0 until iceTo) for (y in board.rows - 2 until board.rows) {
            if (out[x, y] != 0) continue
            val sheen = if (PixelArt.rand(x * 17 + y * 3 + frame / 3) < 0.06f) 1f else 0.55f
            out.put(x, y, ArenaInk.mix(0xFF000000.toInt(), FRESH, sheen * fade))
        }
        if (f < pass(cols)) {
            val palette = mapOf('b' to BODY, 'w' to WINDOW, 'd' to TRIM, 't' to TYRE, 'i' to FRESH)
            Sprites.ZAMBONI.forEachIndexed { r, line ->
                line.forEachIndexed { c, ch ->
                    val x = zx + c
                    val y = top + r
                    val v = palette[ch] ?: return@forEachIndexed
                    // Behind the words and the puck: only where the board is dark.
                    if (x in 0 until cols && board[x, y] == 0) out.put(x, y, v)
                }
            }
        }
        return out
    }
}

/**
 * The home jumbotron: [HockeyBoard] on the shared frame clock, under the house lights (the
 * board's unlit bulbs take [lights]' tint through [LedBoard]'s unlit colour). Animates only
 * when something on it moves.
 */
@Composable
fun ArenaBoard(input: HockeyBoard.Input, lights: HouseLights, modifier: Modifier = Modifier, warmUp: Boolean = false) {
    // The bulbs warm up at the fast rate, then the board runs at the standard step.
    val fast = rememberPixelFrame(PixelClock.FAST, running = warmUp, limit = WarmUp.FRAMES)
    val warming = warmUp && fast < WarmUp.FRAMES
    val step = rememberPixelFrame(PixelClock.STEP, running = input.animated)
    val frame = if (warming) fast else step + if (warmUp) WarmUp.FRAMES else 0
    val grid = remember(input, frame) { HockeyBoard.build(input, frame).let { if (warmUp) WarmUp.mask(it, frame) else it } }
    LedBoard(grid, modifier, unlit = androidx.compose.ui.graphics.Color(lights.unlit))
}

/** A message board (no game on) with the Zamboni doing its rounds behind the words. */
@Composable
fun ZamboniBoard(board: LedGrid, lights: HouseLights, modifier: Modifier = Modifier) {
    val still = rememberReducedMotion()
    val frame = rememberPixelFrame(PixelClock.STEP, running = !still)
    val grid = remember(board, frame) { if (still) board else ZamboniPass.overlay(board, frame) }
    LedBoard(grid, modifier, unlit = androidx.compose.ui.graphics.Color(lights.unlit))
}

/** The crowd strip under the jumbotron. */
@Composable
fun CrowdStrip(ink: Int, lights: HouseLights, modifier: Modifier = Modifier) {
    val still = rememberReducedMotion()
    val frame = rememberPixelFrame(PixelClock.SLOW, running = !still)
    val grid = remember(frame, ink, lights) { Crowd.build(frame, ink, lights) }
    LedBoard(grid, modifier, unlit = androidx.compose.ui.graphics.Color(0xFF000000))
}

/**
 * The slapshot strip, rebuilt only when what it shows changes: pull progress is quantised to
 * [Slapshot.STEPS] stick positions, so dragging a pixel doesn't rebuild the board.
 */
@Composable
fun SlapshotStrip(progress: () -> Float, firing: Boolean, ink: Int, modifier: Modifier = Modifier) {
    val step by remember(progress) { derivedStateOf { Slapshot.quantise(progress()) } }
    val frame = rememberPixelFrame(PixelClock.FAST, running = firing)
    val strip = remember(step, firing, if (firing) frame else 0, ink) {
        Slapshot.build(step.toFloat() / Slapshot.STEPS, firing, frame, ink)
    }
    LedBoard(strip, modifier)
}
