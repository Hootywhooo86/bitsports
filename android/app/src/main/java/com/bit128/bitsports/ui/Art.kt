package com.bit128.bitsports.ui

import java.io.ByteArrayInputStream
import java.io.DataInputStream
import java.util.zip.GZIPInputStream
import kotlin.math.floor

/**
 * The hockey art: skaters, goalies, the goal light, the trophy, the building. Every picture is
 * drawn by the scripts in android/art and packed into art/goalpix.art as material + shade, one
 * byte a pixel, so one drawing works in any team's colours. Pure Kotlin, so tests, widgets and
 * the app all get the same pixels.
 */
object Art {
    /** [w] x [h] is the whole frame; only the [tw] x [th] part at ([x], [y]) is stored. */
    private class Sprite(val w: Int, val h: Int, val x: Int, val y: Int, val tw: Int, val th: Int, val n: Int, val px: ByteArray)

    private const val LEVELS = 8
    // Materials, in the order android/art/model.py numbers them.
    private const val A = 2
    private const val B = 3
    private const val WHITE = 4

    private val sprites: Map<String, Sprite> by lazy {
        val raw = Art::class.java.getResourceAsStream("/art/goalpix.art")?.use { GZIPInputStream(it).readBytes() } ?: return@lazy emptyMap()
        val d = DataInputStream(ByteArrayInputStream(raw))
        (0 until d.readUnsignedShort()).associate {
            val name = String(ByteArray(d.readUnsignedByte()).also(d::readFully), Charsets.US_ASCII)
            val v = IntArray(7) { d.readUnsignedShort() }
            name to Sprite(v[0], v[1], v[2], v[3], v[4], v[5], v[6], ByteArray(v[4] * v[5] * v[6]).also(d::readFully))
        }
    }

    /** Unpacks the art (call off the main thread at launch, so the first picture is instant). */
    fun warmUp() { sprites.size }

    val names: Set<String> get() = sprites.keys
    fun frames(name: String) = sprites[name]?.n ?: 1
    fun width(name: String) = sprites[name]?.w ?: 0
    fun height(name: String) = sprites[name]?.h ?: 0

    // ---------- colours ----------

    /** Every material's eight shades, for one pair of team colours. */
    class Kit internal constructor(internal val px: IntArray, val main: Int, val trim: Int)

    private fun rgb(r: Double, g: Double, b: Double): Int {
        fun c(v: Double) = v.toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (c(r) shl 16) or (c(g) shl 8) or c(b)
    }

    // How bright each shade is, how far it leans to violet-blue shadow, and how far to warm light.
    private val SHADES = arrayOf(
        doubleArrayOf(0.20, .34, .0), doubleArrayOf(0.36, .30, .0), doubleArrayOf(0.55, .20, .0), doubleArrayOf(0.76, .10, .0),
        doubleArrayOf(1.0, .0, .0), doubleArrayOf(1.06, .0, .17), doubleArrayOf(1.08, .0, .46),
    )

    /** Eight shades of [c]: shadows lean violet-blue, highlights warm white, and the last is the cool rim light. */
    fun ramp(c: Int): IntArray {
        val v = doubleArrayOf((c shr 16 and 0xFF).toDouble(), (c shr 8 and 0xFF).toDouble(), (c and 0xFF).toDouble())
        val shadow = doubleArrayOf(28.0, 22.0, 66.0)
        val light = doubleArrayOf(255.0, 246.0, 220.0)
        val rim = doubleArrayOf(140.0, 205.0, 255.0)
        val lum = v[0] * .3 + v[1] * .59 + v[2] * .11
        return IntArray(LEVELS) { i ->
            if (i == LEVELS - 1) rgb(v[0] * .45 + rim[0] * .62, v[1] * .45 + rim[1] * .62, v[2] * .45 + rim[2] * .62)
            else {
                val (k, s, h) = SHADES[i]
                val o = DoubleArray(3) { j -> ((v[j] * k).coerceAtMost(255.0) * (1 - s) + shadow[j] * s * (0.5 + lum / 300)) * (1 - h) + light[j] * h }
                rgb(o[0], o[1], o[2])
            }
        }
    }

    /** Navy and black cloth still needs room for shading on a dark screen. */
    private fun lift(c: Int): Int {
        val r = c shr 16 and 0xFF; val g = c shr 8 and 0xFF; val b = c and 0xFF
        val m = maxOf(r, g, b)
        return when {
            m <= 20 -> 0xFF34363E.toInt()
            m < 96 -> rgb(r * 96.0 / m, g * 96.0 / m, b * 96.0 / m)
            else -> c or (0xFF shl 24)
        }
    }

    private val FIXED = mapOf(
        WHITE to 0xE2E6EE, 5 to 0x2C2E3A, 6 to 0xE2E6EE, 7 to 0xE2A47A, 8 to 0x3A3C4A, 9 to 0x22222C, 10 to 0xBECCDC, 11 to 0xC48A4A,
        12 to 0xDEDED6, 13 to 0x6096BE, 14 to 0xE22232, 15 to 0xF0B230, 16 to 0xB0BACC, 17 to 0xAAB2BE, 18 to 0xB2D4EC, 20 to 0xCED2DE,
        21 to 0x3E425C, 22 to 0xCE9672, 24 to 0xFFECAA, 25 to 0xE2E8F0, 26 to 0xF0BE28, 28 to 0x2854BE, 29 to 0xCE2838,
    )
    private val RAMPS = mapOf(
        1 to intArrayOf(0x04040A, 0x0C0B16, 0x161426, 0x161426, 0x161426, 0x161426, 0x161426, 0x161426),
        23 to intArrayOf(0x3A466E, 0x546492, 0x7486B4, 0x96AAD0, 0xBACCE6, 0xD6E4F4, 0xECF4FC, 0xFFFFFF),
        27 to intArrayOf(0x466896, 0x6086B2, 0x7AA2CA, 0x96BCDC, 0xB0D0EA, 0xC8E1F3, 0xE0F0FA, 0xF6FCFF),
        30 to intArrayOf(0x0C0D1A, 0x14162A, 0x1E223C, 0x2A3050, 0x3A4266, 0x4E587E, 0x68749A, 0x8C9ABE),
        31 to intArrayOf(0x06060E, 0x090A16, 0x0D0F20, 0x12152C, 0x191E3A, 0x22294A, 0x2E375E, 0x3E4A76),
    )
    /** The materials that never change, worked out once. */
    private val base: IntArray by lazy {
        IntArray(256).also { p ->
            FIXED.forEach { (m, c) -> ramp(c or (0xFF shl 24)).copyInto(p, m * LEVELS) }
            RAMPS.forEach { (m, r) -> r.forEachIndexed { i, c -> p[m * LEVELS + i] = c or (0xFF shl 24) } }
        }
    }

    private val kits = LinkedHashMap<Long, Kit>()

    /** Jerseys mostly [main] with [trim] shoulders, stripes and socks; the crowd wears [main]. */
    @Synchronized fun kit(main: Int, trim: Int): Kit = kits.getOrPut((main.toLong() shl 32) or (trim.toLong() and 0xFFFFFFFFL)) {
        if (kits.size > 80) kits.clear()
        val p = base.copyOf()
        val a = ramp(lift(main))
        a.copyInto(p, A * LEVELS); a.copyInto(p, 19 * LEVELS)
        ramp(lift(trim)).copyInto(p, B * LEVELS)
        Kit(p, main, trim)
    }

    /** A team's kit: its board colour, and whichever of its real colours sits furthest from that. */
    fun kitOf(team: String, ink: Int = TeamInk.of(team)): Kit = kitOf(HockeyBoard.colors(team), ink)

    /** The same for a pair of colours: [ink] for the body, the one further from it for the trim. */
    fun kitOf(c: Pair<Int, Int>, ink: Int = c.first): Kit {
        return kit(ink, if (apart(c.first, ink) >= apart(c.second, ink)) c.first else c.second)
    }

    /** The other side when we don't know who they are: plain grey. */
    val visitors: Kit get() = kit(0xFFB4BAC4.toInt(), 0xFF3A4668.toInt())

    private fun apart(a: Int, b: Int): Int {
        fun d(s: Int) = ((a shr s and 0xFF) - (b shr s and 0xFF)).let { it * it }
        return d(16) + d(8) + d(0)
    }

    // ---------- drawing ----------

    /**
     * Draws frame [frame] of [name] with the whole frame's top left at ([x], [y]). [flip] mirrors
     * it; nothing is drawn above [top] or from [bottom] down. [shine] is a glint's position,
     * sweeping across the picture's bright parts. [solid] draws a silhouette in one colour.
     */
    fun draw(g: LedGrid, name: String, frame: Int, x: Int, y: Int, kit: Kit, flip: Boolean = false, top: Int = 0, bottom: Int = g.rows, shine: Int? = null, solid: Int = 0) {
        val s = sprites[name] ?: return
        g.shape()
        val at = Math.floorMod(frame, s.n) * s.tw * s.th
        for (r in 0 until s.th) {
            val yy = y + s.y + r
            if (yy < top || yy >= bottom) continue
            val row = at + r * s.tw
            for (c in 0 until s.tw) {
                val v = s.px[row + c].toInt() and 0xFF
                if (v == 0) continue
                val xx = if (flip) x + s.w - 1 - s.x - c else x + s.x + c
                val m = v / LEVELS
                val lit = shine != null && (m == A || m == WHITE) && (s.x + c + (s.y + r) - shine) in 0..6
                g.put(xx, yy, if (solid != 0) solid else if (lit) mix(kit.px[v], -1, .65f) else kit.px[v])
            }
        }
    }

    /** The colour at one pixel of a picture (0 where it's clear), for bending one out of shape. */
    fun pixel(name: String, frame: Int, x: Int, y: Int, kit: Kit): Int {
        val s = sprites[name] ?: return 0
        val c = x - s.x; val r = y - s.y
        if (c !in 0 until s.tw || r !in 0 until s.th) return 0
        val v = s.px[Math.floorMod(frame, s.n) * s.tw * s.th + r * s.tw + c].toInt() and 0xFF
        return if (v == 0) 0 else kit.px[v]
    }

    fun mix(from: Int, to: Int, t: Float): Int {
        fun m(s: Int): Int { val a = from shr s and 0xFF; return (a + ((to shr s and 0xFF) - a) * t).toInt().coerceIn(0, 255) }
        return (0xFF shl 24) or (m(16) shl 16) or (m(8) shl 8) or m(0)
    }

    private val BAYER = intArrayOf(0, 8, 2, 10, 12, 4, 14, 6, 3, 11, 1, 9, 15, 7, 13, 5)

    /** Blends light of [color] over the picture; [amount] (0..1 per pixel) is dithered into five steps, never smooth. */
    inline fun light(g: LedGrid, color: Int, x0: Int, y0: Int, x1: Int, y1: Int, amount: (Int, Int) -> Float) {
        g.shape()
        for (y in y0.coerceAtLeast(0) until y1.coerceAtMost(g.rows)) for (x in x0.coerceAtLeast(0) until x1.coerceAtMost(g.cols)) {
            val a = amount(x, y)
            if (a <= 0.02f) continue
            val step = steps(a, x, y)
            if (step > 0f) g.put(x, y, mix(g[x, y], color, step))
        }
    }

    fun steps(a: Float, x: Int, y: Int): Float = (floor(a.coerceIn(0f, 1f) * 5 + (BAYER[(y and 3) * 4 + (x and 3)] + .5f) / 16f) / 5f).coerceAtMost(1f)

    /** A cone of light from ([cx], [cy]) at [angle] (radians), [half] wide, fading out over [reach]. */
    fun beam(g: LedGrid, cx: Int, cy: Int, angle: Double, half: Double, reach: Int, color: Int, strength: Float, bottom: Int = g.rows) {
        val dx = Math.cos(angle).toFloat(); val dy = Math.sin(angle).toFloat(); val spread = Math.tan(half).toFloat()
        light(g, color, 0, 0, g.cols, bottom) { x, y ->
            val px = x - cx; val py = y - cy
            val along = px * dx + py * dy
            if (along <= 0f || along > reach) 0f else {
                val off = kotlin.math.abs(px * dy - py * dx) / (along * spread + 1.5f)
                if (off >= 1f) 0f else strength * (1f - along / reach) * (1f - off * off)
            }
        }
    }

    /** Turns the lights down over the picture so far: [t] of the way to [to]. */
    fun shade(g: LedGrid, t: Float, bottom: Int = g.rows, to: Int = 0xFF070818.toInt()) {
        if (t <= 0f) return
        g.shape()
        for (y in 0 until bottom) for (x in 0 until g.cols) g.put(x, y, mix(g[x, y], to, t))
    }

    fun widthOf(s: String, scale: Int) = PixelFont.width(s, scale)

    /** Bevelled block lettering for words that aren't drawn ahead of time (scores, milestones): art, not text. */
    fun big(g: LedGrid, s: String, x: Int, y: Int, scale: Int, kit: Kit) {
        val cells = HashSet<Int>()
        // The board font's strokes are thin for a poster: smaller sizes are thickened by a pixel.
        val bold = if (scale <= 3) 1 else 0
        PixelFont.cells(s, x, y, scale) { cx, cy -> for (dy in 0..bold) for (dx in 0..bold) cells += (cy + dy + 64) * 1024 + cx + dx + 256 }
        fun has(cx: Int, cy: Int) = (cy + 64) * 1024 + cx + 256 in cells
        val h = PixelFont.H * scale
        g.shape()
        for (k in cells) { val cx = k % 1024 - 256; val cy = k / 1024 - 64; for (dy in -1..scale + 1) for (dx in -1..scale + 1) g.put(cx + dx, cy + dy, kit.px[LEVELS]) }
        for (k in cells) { val cx = k % 1024 - 256; val cy = k / 1024 - 64; for (d in 1..scale) g.put(cx + d, cy + d, kit.px[B * LEVELS + 3]) }
        for (k in cells) {
            val cx = k % 1024 - 256; val cy = k / 1024 - 64
            val t = (cy - y).toFloat() / h
            val level = if (t < .5f) 6.4f - 3f * t / .5f else 2.8f + 2.4f * (t - .5f) / .5f
            g.put(cx, cy, when {
                !has(cx, cy - 1) -> kit.px[WHITE * LEVELS + 6]
                !has(cx - 1, cy) -> kit.px[WHITE * LEVELS + 5]
                else -> kit.px[A * LEVELS + floor(level + (BAYER[(cy and 3) * 4 + (cx and 3)] + .5f) / 16f).toInt().coerceIn(1, 6)]
            })
        }
    }

    fun bigCenter(g: LedGrid, s: String, y: Int, scale: Int, kit: Kit) = big(g, s, (g.cols - PixelFont.width(s, scale)) / 2, y, scale, kit)
}
