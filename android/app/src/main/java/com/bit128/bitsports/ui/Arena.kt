package com.bit128.bitsports.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sin

/**
 * The building under the scoreboard, 128 x 56: the lower bowl, the glass, the boards and a wide
 * sheet of ice, with your game going on in it. What happens follows the game: laps under the
 * spotlights before it, a rush at the net while it's on (a power play adds a man, an empty net is
 * really empty), the ice machine between periods, and the winners jumping about after. A big
 * save, hit or fight is played out here. Pure, so it's tested.
 */
object ArenaScene {
    const val COLS = 128
    const val ROWS = 56
    /** One rush, there and gone. */
    const val RUSH = 84
    /** How long a flash (save, hit, fight) takes over the ice. */
    const val PLAY = 26
    /** The wave goes round about once every [WAVE_EVERY] frames. */
    const val WAVE_EVERY = 150

    enum class Mode { DARK, WARM_UP, FACE_OFF, RUSH, MACHINE, WON }

    data class Scene(
        val mode: Mode,
        val home: Art.Kit,
        val away: Art.Kit,
        val lights: HouseLights = HouseLights.LIVE,
        /** The side with the extra skater: true home, false away, null even strength. */
        val powerPlay: Boolean? = null,
        /** The side whose net is empty. */
        val pulled: Boolean? = null,
        val overtime: Boolean = false,
        /** After the final: did the home side win? */
        val homeWon: Boolean = true,
    )

    /** Everything stands on this row; the far side of the ice is [FAR]. */
    private const val NEAR = 52
    private const val FAR = 44
    private const val FEET = 46
    private const val WHITE = 0xFFFFFFFF.toInt()
    private const val FROST = 0xFFDFF3FF.toInt()

    /** Where the wave's crest is on [frame], or null when it isn't going round. */
    fun waveAt(frame: Int): Int? = (Math.floorMod(frame, WAVE_EVERY) * 4 - 14).takeIf { it < COLS + 14 }

    fun build(s: Scene, frame: Int, flash: HockeyBoard.Flash? = null, age: Int = 0): LedGrid {
        val g = LedGrid(COLS, ROWS)
        val f = frame.coerceAtLeast(0)
        val playing = flash != null && age in 0 until PLAY
        val roar = s.mode == Mode.WON || (playing && age > 5)
        Art.draw(g, if (roar) "rinkroar" else "rink", if (roar) f / 2 else f / 5, 0, -8, s.home)
        if (!roar && s.lights == HouseLights.LIVE) waveAt(f)?.let { wave(g, s.home, it, f) }
        when (s.lights) {
            HouseLights.DIM -> Art.shade(g, .52f)
            HouseLights.LIVE -> if (f % 3 == 0) cameras(g, f)
            HouseLights.FINAL -> Art.light(g, 0xFFFFB066.toInt(), 0, 0, COLS, ROWS) { _, _ -> .16f }
        }
        if (playing) play(g, s, flash!!, age) else when (s.mode) {
            Mode.DARK -> spots(g, f)
            Mode.WARM_UP -> warmUp(g, s, f)
            Mode.FACE_OFF -> faceOff(g, s, f)
            Mode.RUSH -> rush(g, s, f)
            Mode.MACHINE -> machine(g, s, f)
            Mode.WON -> won(g, s, f)
        }
        return g
    }

    // ---------- pieces ----------

    /** The part of the crowd at the wave's crest is on its feet: the cheering picture shows through there. */
    private fun wave(g: LedGrid, kit: Art.Kit, crest: Int, f: Int) {
        g.shape()
        for (y in 0 until 19) for (x in (crest - 16).coerceAtLeast(0) until (crest + 16).coerceAtMost(COLS)) {
            // Whole fans (4 columns or so) are up or down; fewer of them further from the crest.
            if (PixelArt.rand((x / 4) * 7 + (y / 6) * 131) < abs(x / 4 * 4 - crest) / 16f) continue
            Art.pixel("rinkroar", 0, x, y + 8, kit).let { if (it != 0) g.put(x, y, it) }
        }
    }

    private fun cameras(g: LedGrid, f: Int) {
        g.shape()
        for (k in 0 until 2) {
            val x = (PixelArt.rand(f * 31 + k * 7) * COLS).toInt(); val y = (PixelArt.rand(f * 17 + k * 13) * 18).toInt()
            g.put(x, y, WHITE); for ((dx, dy) in listOf(-1 to 0, 1 to 0, 0 to -1, 0 to 1)) g.put(x + dx, y + dy, 0xFF9FC0F0.toInt())
        }
    }

    private fun spots(g: LedGrid, f: Int) {
        for (k in 0..2) Art.beam(g, 16 + k * 48, -12, Math.toRadians(90 + 32 * sin(f * .045 + k * 2.1)), .15, 84, if (k == 1) 0xFFFFF0C4.toInt() else 0xFFBCD8FF.toInt(), .62f)
    }

    private fun shadow(g: LedGrid, cx: Int, y: Int, half: Int = 14) = Art.light(g, 0xFF1B2B52.toInt(), cx - half, y - 2, cx + half, y + 2) { x, yy ->
        val dx = (x - cx).toFloat() / half; val dy = (yy - y) / 2f; if (dx * dx + dy * dy < 1f) .55f else 0f
    }

    /** A small figure with his middle at [cx] and his skates on row [y]. */
    private fun man(g: LedGrid, name: String, frame: Int, cx: Int, y: Int, kit: Art.Kit, left: Boolean = false, lift: Int = 0) {
        shadow(g, cx, y)
        Art.draw(g, name, frame, cx - 30, y - lift - if (Art.height(name) == 60) 56 else FEET, kit, flip = left)
    }

    private fun puck(g: LedGrid, x: Int, y: Int) { g.shape(); for (dx in 0..3) { g.put(x + dx, y, 0xFF3C4250.toInt()); g.put(x + dx, y + 1, 0xFF0C0D14.toInt()) } }

    private fun spray(g: LedGrid, x: Int, y: Int, f: Int, left: Boolean, n: Int = 14) {
        g.shape()
        for (i in 0 until n) {
            val t = PixelArt.rand(i * 3 + f * 101)
            g.put(x + (if (left) 1 else -1) * (t * 13).toInt(), y - (PixelArt.rand(i * 3 + 1 + f * 57) * (2 + 7 * t)).toInt(), if (i % 2 == 0) FROST else WHITE)
        }
    }

    // ---------- what's going on ----------

    /** Before the game: laps in the dark under the moving spotlights. */
    private fun warmUp(g: LedGrid, s: Scene, f: Int) {
        val lap = COLS + 70
        for (k in 0..1) man(g, "mskate", f / 2 + k * 3, COLS + 35 - Math.floorMod(f * 2 + k * 84, lap), FAR, s.away, left = true)
        for (k in 0..1) man(g, "mskate", f / 2 + k * 4, Math.floorMod(f * 2 + k * 92, lap) - 35, NEAR, s.home)
        spots(g, f)
    }

    /** The last hour: both centres are down over the dot. */
    private fun faceOff(g: LedGrid, s: Scene, f: Int) {
        g.shape()
        for (a in 0 until 90) g.put(64 + (kotlin.math.cos(a * .0698) * 25).toInt(), 49 + (sin(a * .0698) * 5).toInt(), 0xFF3A66C8.toInt())
        for (dx in -2..2) g.put(64 + dx, 49, 0xFFD82C3C.toInt())
        man(g, "mdraw", f / 6, 46, NEAR, s.away)
        man(g, "mdraw", f / 6 + 1, 82, NEAR, s.home, left = true)
        puck(g, 62, 36 + intArrayOf(0, 1, 1, 2, 1, 1)[f / 2 % 6])
        spots(g, f)
    }

    /**
     * A rush: in over the line, a slapshot, and the goalie comes up with it. The home side goes
     * right, then the away side goes left. A man up brings a second skater; a pulled goalie means
     * nobody's home, and the one who left is still racing for the bench.
     */
    private fun rush(g: LedGrid, s: Scene, f: Int) {
        val turn = f / RUSH
        // On a power play or against an empty net, the side with the edge does the attacking.
        val homeAttacks = s.powerPlay ?: s.pulled?.not() ?: (turn % 2 == 0)
        val left = !homeAttacks
        val (us, them) = if (homeAttacks) s.home to s.away else s.away to s.home
        val empty = s.pulled == !homeAttacks
        fun x(v: Int) = if (left) COLS - 1 - v else v
        val k = f % RUSH
        Art.draw(g, "mnet", 0, x(107) - 17, FAR + 3 - 27, us, flip = left)
        val shot = 40
        // The goalie: set, then up with the glove, holding it a beat for the whistle.
        if (!empty) man(g, if (k in shot + 5..shot + 22) "msave" else "mgoalie", if (k in shot + 5..shot + 22) (k - shot - 4).coerceAtMost(3) else f / 5, x(103), NEAR - 3, them, left = left)
        else { val r = k * 2; if (r < 110) man(g, "mleave", k, x(92 - r), FAR - 2, them, left = !left) }
        if (s.powerPlay != null || empty) {
            val bx = if (k < 30) -56 + k * 3 else 34 + minOf(k - 30, 8)
            man(g, "mskate", if (k < 34) k else 34 + k / 6, x(bx), FAR, us, left)
        }
        when {
            k < shot - 6 -> {
                val px = -34 + k * 3
                man(g, "mskate", k, x(px), NEAR, us, left)
                puck(g, x(px + 26) - if (left) 3 else 0, NEAR - 1)
                if (k % 4 == 0) spray(g, x(px - 10), NEAR, k, left, 7)
            }
            k < shot + 10 -> {
                val pose = intArrayOf(0, 1, 2, 3, 4, 5, 6, 7)[(k - shot + 6).coerceIn(0, 7)]
                val px = 68 + (k - shot + 6).coerceAtMost(6)
                man(g, "mslap", pose, x(px), NEAR, us, left)
                if (k < shot) puck(g, x(76) - if (left) 3 else 0, NEAR - 1)
                if (k in shot..shot + 2) spray(g, x(84), NEAR, k, left, 20)
            }
            // Peeling off up ice.
            else -> { val px = 74 - (k - shot - 10) * 4; if (px > -34) man(g, "mskate", k, x(px), NEAR, us, !left) }
        }
        // The shot, and what became of it.
        val t = k - shot
        if (t in 0..4) {
            val px = 78 + t * if (empty) 6 else 9; val py = if (empty) NEAR - 3 else NEAR - 4 - t * 8
            puck(g, x(px), py)
            g.shape(); for (i in 1..8) g.put(x(px - i * 2), py + (if (empty) 0 else i * 3 / 2), if (i < 4) WHITE else 0xFF9CC8E6.toInt())
        }
        if (empty && t in 5..24) { puck(g, x(106), NEAR - 5); lamp(g, x(107) - 18, f) }
        if (!empty && t in 5..8) star(g, x(119), 9, t - 5)
        if (s.overtime && k in shot + 12..RUSH) Art.draw(g, "tOT", 0, 20, 1, s.home, shine = (k - shot - 12) * 8)
    }

    private fun lamp(g: LedGrid, x: Int, f: Int) {
        Art.light(g, 0xFFFF2838.toInt(), 0, 0, COLS, ROWS) { px, py -> .7f - hypot((px - x - 18).toFloat(), (py - 8).toFloat()) / 70f }
        Art.draw(g, "mlamp", f, x, -6, Art.visitors)
    }

    private fun star(g: LedGrid, x: Int, y: Int, age: Int) {
        g.shape()
        val r = 2 + age * 2
        for (d in 1..r) for ((dx, dy) in listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)) g.put(x + dx * d, y + dy * d, WHITE)
        for (d in 1..r / 2) for ((dx, dy) in listOf(1 to 1, -1 to 1, 1 to -1, -1 to -1)) g.put(x + dx * d, y + dy * d, PixelArt.GOLD)
    }

    /** Between periods: one long pass, wet ice shining behind it. */
    private fun machine(g: LedGrid, s: Scene, f: Int) {
        val span = COLS + 80
        val x = f % (span + 50) - 56
        Art.light(g, 0xFFF4FBFF.toInt(), 0, 40, COLS, ROWS) { px, py ->
            if (px < x + 8 && py > 41) .30f + (if ((px + py * 2) % 26 < 5) .45f else 0f) - (x - px).coerceAtLeast(0) / 420f else 0f
        }
        shadow(g, x + 27, NEAR, 24)
        Art.draw(g, "mzam", f / 2, x, NEAR - 36, s.home)
        spots(g, f)
    }

    /** After the horn: the winners, and paper coming down. */
    private fun won(g: LedGrid, s: Scene, f: Int) {
        val kit = if (s.homeWon) s.home else s.away
        man(g, "mwin", f / 3, 100, FAR + 3, kit)
        val hop = intArrayOf(0, 1, 2, 3, 4, 5)
        for ((k, x) in listOf(22, 60).withIndex()) { val p = hop[(f / 2 + k * 3) % 6]; man(g, "mjump", p, x, NEAR, kit, left = k == 1, lift = if (p in 2..4) 3 else 0) }
        g.shape()
        val c = listOf(kit.main, WHITE, PixelArt.GOLD)
        for (i in 0 until 26) { val y = ((PixelArt.rand(i * 3 + 1) * ROWS).toInt() + f * (1 + i % 2)) % ROWS; val x = (PixelArt.rand(i * 3) * COLS + sin((f + i) * .5) * 2).toInt(); g.put(x, y, c[i % 3]); if ((f + i) % 3 != 0) g.put(x + 1, y, c[i % 3]) }
    }

    /** Nobody here yet: the lights are down and the goalie shuffles in his crease under one spotlight. */
    fun empty(kit: Art.Kit, f: Int): LedGrid {
        val g = LedGrid(COLS, ROWS)
        Art.draw(g, "rink", 0, 0, -8, kit)
        Art.shade(g, .62f)
        Art.beam(g, 64, -14, Math.toRadians(90 + 2.5 * sin(f * .05)), .2, 92, 0xFFFFF0C4.toInt(), .8f)
        Art.draw(g, "mnet", 0, 47, FAR - 24, kit)
        man(g, "mgoalie", f / 7, 64 + (sin(f * .06) * 5).toInt(), NEAR, kit)
        puck(g, 22, NEAR)
        return g
    }

    // ---------- the big moments ----------

    private fun play(g: LedGrid, s: Scene, flash: HockeyBoard.Flash, age: Int) {
        val (us, them) = if (flash.home) s.home to s.away else s.away to s.home
        val left = flash.home // the home goalie's net is on the left, so he faces a shot from the right
        fun x(v: Int) = if (left) COLS - 1 - v else v
        fun word(name: String, at: Int) { if (age >= at) Art.draw(g, name, 0, x(44) - 44, intArrayOf(-20, -6, 4, 1)[(age - at).coerceAtMost(3)], us, shine = (age - at - 3) * 9) }
        when (flash.kind) {
            HockeyBoard.Flash.Kind.SAVE -> {
                Art.draw(g, "mnet", 0, x(107) - 17, FAR + 3 - 27, us, flip = left)
                man(g, "mslap", (age + 4).coerceAtMost(7), x(40), NEAR, them, left)
                man(g, if (age < 4) "mgoalie" else "msave", if (age < 4) 0 else (age - 3).coerceAtMost(3), x(98), NEAR - 2, us, left)
                if (age in 1..4) { val px = 50 + age * 14; val py = NEAR - 4 - age * 8; puck(g, x(px), py); g.shape(); for (i in 1..9) g.put(x(px - i * 2), py + i, FROST) }
                if (age in 5..8) star(g, x(115), 9, age - 5)
                word("tSAVE", 7)
            }
            HockeyBoard.Flash.Kind.HIT -> {
                val at = 6
                val hitter = if (age < at) 8 + age * 8 else 54 + (age - at).coerceAtMost(4)
                val victim = if (age < at) 72 else 72 + ((age - at) * 6).coerceAtMost(38)
                man(g, "mfall", if (age < at) 0 else (age - at + 1).coerceAtMost(3), x(victim), NEAR, them, left, lift = intArrayOf(0, 3, 4, 1, -4, -9)[(age - at).coerceIn(0, 5)])
                man(g, "mhit", if (age < at - 2) 0 else if (age < at) 1 else if (age < at + 4) 2 else 3, x(hitter), NEAR, us, left)
                if (age in at..at + 3) { star(g, x(72), 26, age - at); spray(g, x(78), NEAR, age, !left, 40) }
                word("tHIT", at + 3)
            }
            HockeyBoard.Flash.Kind.FIGHT -> {
                val sway = if (age / 3 % 2 == 0) 0 else 1
                // Gloves and sticks all over the ice.
                g.shape()
                for ((gx, gy) in listOf(26 to 50, 34 to 53, 92 to 49, 101 to 53)) for (dy in 0..1) for (dx in 0..3) g.put(gx + dx, gy + dy, if (dy == 0) 0xFF5A5E70.toInt() else 0xFF22242E.toInt())
                for (i in 0 until 20) { g.put(10 + i, 54 - i / 8, 0xFFC48A4A.toInt()); g.put(100 + i, 51 + i / 7, 0xFFC48A4A.toInt()) }
                man(g, "mfight", age / 2 + 2, 77 + sway, NEAR, them, left = true)
                man(g, "mfight", age / 2, 51 - sway, NEAR, us)
                if (age % 4 == 2) star(g, if (age % 8 == 2) 68 else 60, 18, 0)
                word("tFIGHT", 14)
            }
        }
    }

    // ---------- from a game ----------

    /** What the building looks like for [i], the board above it. */
    fun of(i: HockeyBoard.Input, lights: HouseLights): Scene {
        val home = Art.kitOf(i.homeColors, i.homeInk ?: HockeyBoard.led(i.homeColors))
        val away = Art.kitOf(i.awayColors, i.awayInk ?: HockeyBoard.led(i.awayColors))
        val z = i.zone
        val mode = when {
            lights == HouseLights.FINAL -> Mode.WON
            lights == HouseLights.DIM -> if (z is HockeyBoard.Zone.Countdown) Mode.FACE_OFF else Mode.WARM_UP
            z is HockeyBoard.Zone.Zamboni -> Mode.MACHINE
            else -> Mode.RUSH
        }
        return Scene(
            mode, home, away, if (mode == Mode.MACHINE) HouseLights.DIM else lights,
            powerPlay = (z as? HockeyBoard.Zone.PowerPlay)?.let { p -> if (p.text.startsWith(i.home)) true else if (p.text.startsWith(i.away)) false else null },
            pulled = (z as? HockeyBoard.Zone.GoaliePulled)?.let { it.team == i.home },
            overtime = i.clock.contains("OT") && lights == HouseLights.LIVE,
            homeWon = (i.homeScore ?: 0) >= (i.awayScore ?: 0),
        )
    }
}

/** The arena under a board, on the shared clock. Reduced motion holds one good frame. */
@Composable
fun ArenaView(scene: ArenaScene.Scene, modifier: Modifier = Modifier, flash: HockeyBoard.Flash? = null) {
    val still = rememberReducedMotion()
    val frame = rememberPixelFrame(PixelClock.STEP, running = !still)
    val from = remember(flash?.id) { frame }
    // Under reduced motion a big play is one held picture for a few seconds.
    var held by remember(flash?.id) { mutableStateOf(still && flash != null) }
    LaunchedEffect(flash?.id) { if (held) { kotlinx.coroutines.delay(3_000); held = false } }
    val age = if (still) (if (held) ArenaScene.PLAY - 4 else ArenaScene.PLAY) else frame - from
    val grid = remember(scene, frame, flash?.id, held) { ArenaScene.build(scene, if (still) STILL else frame + STILL, flash, age) }
    ArtImage(grid, modifier)
}

/** A frame with everyone on the ice: where the scene starts, and where it stays under reduced motion. */
private const val STILL = 32

/** A picture with no lettering in it: one bitmap pixel a cell, scaled up hard-edged, so it's cheap to animate. */
@Composable
fun ArtImage(grid: LedGrid, modifier: Modifier = Modifier) {
    val image = remember(grid) { Bitmap.createBitmap(grid.cells, grid.cols, grid.rows, Bitmap.Config.ARGB_8888).asImageBitmap() }
    Canvas(modifier.fillMaxWidth().aspectRatio(grid.cols.toFloat() / grid.rows)) {
        drawImage(image, dstSize = IntSize(size.width.toInt(), size.height.toInt()), filterQuality = FilterQuality.None)
    }
}

/**
 * One small picture (a jersey, a tab icon), at whole screen pixels per cell so it stays crisp.
 * Give [names] biggest first: whichever fills [size] best at a whole scale is used. [grey] drains
 * the colour, for things that aren't selected.
 */
@Composable
fun ArtIcon(names: List<String>, kit: Art.Kit, size: Dp, modifier: Modifier = Modifier, frame: Int = 0, grey: Boolean = false, height: Dp = size) {
    Canvas(modifier.size(size, height)) {
        fun scale(n: String) = minOf(this.size.width.toInt() / Art.width(n).coerceAtLeast(1), this.size.height.toInt() / Art.height(n).coerceAtLeast(1)).coerceAtLeast(1)
        val name = names.maxByOrNull { val w = Art.width(it) * scale(it); if (w > this.size.width) -w else w } ?: return@Canvas
        if (Art.width(name) == 0) return@Canvas
        val k = scale(name)
        val image = IconCache.get(name, frame, kit, grey)
        drawImage(
            image, dstOffset = IntOffset((this.size.width.toInt() - image.width * k) / 2, (this.size.height.toInt() - image.height * k) / 2),
            dstSize = IntSize(image.width * k, image.height * k), filterQuality = FilterQuality.None,
        )
    }
}

/** Small pictures already coloured in, so a list of teams scrolls without redrawing any. */
private object IconCache {
    private val images = object : LinkedHashMap<String, androidx.compose.ui.graphics.ImageBitmap>(64, .75f, true) {
        override fun removeEldestEntry(e: MutableMap.MutableEntry<String, androidx.compose.ui.graphics.ImageBitmap>) = size > 160
    }

    fun get(name: String, frame: Int, kit: Art.Kit, grey: Boolean) = images.getOrPut("$name/$frame/${kit.main}/${kit.trim}/$grey") {
        val g = LedGrid(Art.width(name), Art.height(name))
        Art.draw(g, name, frame, 0, 0, kit)
        if (grey) for (i in g.cells.indices) if (g.cells[i] != 0) {
            val c = g.cells[i]
            val l = ((c shr 16 and 0xFF) * .3f + (c shr 8 and 0xFF) * .59f + (c and 0xFF) * .11f) * .62f + 14
            g.cells[i] = (0xFF shl 24) or (l.toInt() shl 16) or ((l * 1.02f).toInt() shl 8) or (l * 1.12f).toInt()
        }
        Bitmap.createBitmap(g.cells, g.cols, g.rows, Bitmap.Config.ARGB_8888).asImageBitmap()
    }
}

/** An empty page: a goalie on his own in a dark building, waiting for something to do. */
@Composable
fun EmptyArt(accent: Int, modifier: Modifier = Modifier) {
    val still = rememberReducedMotion()
    val frame = rememberPixelFrame(PixelClock.STEP, running = !still)
    val grid = remember(frame, accent) { ArenaScene.empty(Art.kit(accent, 0xFF22283C.toInt()), frame) }
    ArtImage(grid, modifier)
}
