package com.bit128.bitsports.ui

import kotlin.math.roundToInt

/**
 * A [LedGrid] as smooth pixel art: plain shapes as solid squares of [cell] pixels, the finer
 * layer ([LedGrid.detail], the rink) at its own resolution, and every piece of text in
 * [FineFont] inside the box its 5x7 letters would fill. Pure Kotlin, so the home-screen widgets,
 * the app's boards and the tests all draw exactly the same pixels.
 */
object LedRaster {
    const val GROUND = 0xFF0D0D0D.toInt()
    private const val BLACK = 0xFF000000.toInt()

    class Image(val width: Int, val height: Int, val pixels: IntArray)

    /** [unlit]: the colour of a dark LED (null leaves it as the ground). */
    fun render(grid: LedGrid, cell: Int, unlit: Int? = null, ground: Int = GROUND): Image {
        val w = grid.cols * cell
        val h = grid.rows * cell
        val px = IntArray(w * h) { ground }
        fun rect(x0: Float, y0: Float, x1: Float, y1: Float, c: Int) {
            val l = x0.roundToInt().coerceIn(0, w); val r = x1.roundToInt().coerceIn(0, w)
            val t = y0.roundToInt().coerceIn(0, h); val b = y1.roundToInt().coerceIn(0, h)
            for (y in t until b) { val o = y * w; for (x in l until r) px[o + x] = c }
        }
        // Text the fine font redraws: those LEDs are left dark underneath.
        val covered = BooleanArray(grid.cols * grid.rows)
        for (r in grid.runs) for (y in r.y until r.y + PixelFont.H * r.scale) for (x in r.x until r.x + r.w) {
            if (x in 0 until grid.cols && y in 0 until grid.rows) covered[y * grid.cols + x] = true
        }
        for (y in 0 until grid.rows) for (x in 0 until grid.cols) {
            val i = y * grid.cols + x
            val v = grid.cells[i]
            val c = when {
                v == 0 -> unlit ?: continue
                v == BLACK -> continue
                covered[i] && grid.owner[i] in grid.textOwners -> unlit ?: continue
                else -> v
            }
            rect((x * cell).toFloat(), (y * cell).toFloat(), ((x + 1) * cell).toFloat(), ((y + 1) * cell).toFloat(), c)
        }
        grid.detail?.let { d ->
            val f = cell.toFloat() / d.scale
            val ox = d.x * cell.toFloat(); val oy = d.y * cell.toFloat()
            rect(ox, oy, ox + d.grid.cols * f, oy + d.grid.rows * f, ground)
            for (y in 0 until d.grid.rows) for (x in 0 until d.grid.cols) {
                val v = d.grid[x, y]
                if (v == 0 || v == BLACK) continue
                rect(ox + x * f, oy + y * f, ox + (x + 1) * f, oy + (y + 1) * f, v)
            }
        }
        for (r in grid.runs) text(r, cell, ::rect)
        return Image(w, h, px)
    }

    /** One run of text in [FineFont]: font pixels of half an LED (at scale 1), centred in the LED box's height. */
    private fun text(r: LedGrid.TextRun, cell: Int, rect: (Float, Float, Float, Float, Int) -> Unit) {
        val u = cell * r.scale / 2f
        val boxL = r.x * cell.toFloat()
        val boxW = r.w * cell.toFloat()
        val tw = FineFont.width(r.s) * u
        var pen = when (r.align) { 1 -> boxL + (boxW - tw) / 2; 2 -> boxL + boxW - tw; else -> boxL }
        pen = (pen / u).roundToInt() * u // keep the font's pixels on its own grid
        val boxH = PixelFont.H * r.scale * cell.toFloat()
        val base = r.y * cell + ((boxH - FineFont.CAP * u) / 2 / u).roundToInt() * u + FineFont.CAP * u
        for (ch in r.s) {
            val g = FineFont.glyph(ch)
            if (g == null) { pen += FineFont.SPACE * u; continue }
            g.rows.forEachIndexed { row, line ->
                val top = base - (g.top - row) * u
                line.forEachIndexed { col, c -> if (c == '#') rect(pen + (g.left + col) * u, top, pen + (g.left + col + 1) * u, top + u, r.argb) }
            }
            pen += g.advance * u
        }
    }
}
