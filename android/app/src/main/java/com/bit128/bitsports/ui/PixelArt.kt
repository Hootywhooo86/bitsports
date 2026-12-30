package com.bit128.bitsports.ui

/**
 * Shared colours, flames and motion helpers for the animations. The figures themselves are in [Art].
 */
object PixelArt {
    const val STICK = 0xFFC89A5A.toInt()
    const val SKATE = 0xFFD8D8D8.toInt()
    const val PANTS = 0xFF2A2A2A.toInt()
    const val SKIN = 0xFFE8B48A.toInt()
    const val GOLD = 0xFFFFD95E.toInt()
    const val SILVER = 0xFFC8CDD2.toInt()
    const val ICE_LINE = 0xFF1C2C44.toInt()

    /** A flame, [h] rows tall (1..10), flickering with [frame]. */
    fun flame(g: LedGrid, x: Int, bottom: Int, h: Int, frame: Int, w: Int = 7) {
        g.shape()
        for (row in 0 until h) {
            val y = bottom - row
            val t = row.toFloat() / h
            val half = ((1f - t) * w / 2f + 0.5f).toInt().coerceAtLeast(if (row < h - 1) 1 else 0)
            val wobble = if ((frame + row) % 3 == 0) 1 else if ((frame + row) % 3 == 1) -1 else 0
            val cx = x + w / 2 + if (row > 1) wobble else 0
            for (dx in -half..half) {
                val c = when {
                    t < 0.3f && kotlin.math.abs(dx) <= half / 2 -> 0xFFFFF2B0.toInt()
                    t < 0.6f -> 0xFFFFB020.toInt()
                    else -> 0xFFFF5A1F.toInt()
                }
                g.put(cx + dx, y, c)
            }
        }
    }

    /** Deterministic noise so every frame of an animation is the same each run (and testable). */
    fun rand(seed: Int): Float {
        var x = seed * 374761393 + 668265263
        x = (x xor (x ushr 13)) * 1274126177
        return ((x xor (x ushr 16)) and 0x7fffffff) / 2147483647f
    }

    /** All lit cells of [s] drawn at scale [scale] with its left edge at [x] and top at [y]. */
    fun textCells(s: String, x: Int, y: Int, scale: Int = 1): List<Pair<Int, Int>> {
        val out = ArrayList<Pair<Int, Int>>()
        PixelFont.cells(s, x, y, scale) { cx, cy -> out += cx to cy }
        return out
    }

    /**
     * Pixels flying in from a start point to their places in some text: at [t] = 0 they're all at
     * the start, at 1 they spell it. Drawn as one shape (not text) while moving.
     */
    fun converge(g: LedGrid, targets: List<Pair<Int, Int>>, fromX: Int, fromY: Int, t: Float, colors: List<Int>, seed: Int = 7) {
        g.shape()
        val e = 1f - (1f - t.coerceIn(0f, 1f)).let { it * it * it }
        targets.forEachIndexed { i, (tx, ty) ->
            // Each pixel takes a slightly different curve so they swarm instead of sliding in a block.
            val bend = (rand(seed + i) - 0.5f) * 40f * (1f - e)
            val x = fromX + (tx - fromX) * e + bend
            val y = fromY + (ty - fromY) * e - bend * 0.5f
            g.put(x.toInt(), y.toInt(), colors[i % colors.size])
        }
    }

    /** Clears a box (with a 1-LED margin) so text drawn there touches nothing. */
    fun clearFor(g: LedGrid, s: String, x: Int, y: Int, scale: Int = 1) {
        g.fill(x - 2, y - 2, PixelFont.width(s, scale) + 4, PixelFont.H * scale + 4, 0)
    }

    fun clearForCenter(g: LedGrid, s: String, y: Int, scale: Int = 1) =
        clearFor(g, s, (g.cols - PixelFont.width(s, scale)) / 2, y, scale)
}
