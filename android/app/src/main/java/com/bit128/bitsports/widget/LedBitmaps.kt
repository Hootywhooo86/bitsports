package com.bit128.bitsports.widget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import com.bit128.bitsports.ui.LedGrid

/**
 * A [LedGrid] as a small RGB_565 bitmap for widgets and notifications. Updates to either have to
 * fit through a 1 MB binder call, so [cell] stays small and the launcher or shade scales it up.
 * Pure black cells (outside the rink's boards) and unlit cells take the card's ground colour.
 */
object LedBitmaps {
    const val GROUND = 0xFF0D0D0D.toInt()
    private const val UNLIT = 0xFF1A1A1A.toInt()
    private const val BLACK = 0xFF000000.toInt()

    /** [dots]: round LEDs with gaps (the old look); false: smooth pixel art, edge to edge (see [LedRaster]). */
    fun render(grid: LedGrid, cell: Int = 4, dots: Boolean = false, unlit: Int = UNLIT): Bitmap {
        if (!dots) {
            val img = com.bit128.bitsports.ui.LedRaster.render(grid, cell, ground = GROUND)
            dither565(img.pixels, img.width)
            return Bitmap.createBitmap(img.pixels, img.width, img.height, Bitmap.Config.RGB_565)
        }
        val bmp = Bitmap.createBitmap(grid.cols * cell, grid.rows * cell, Bitmap.Config.RGB_565)
        val c = Canvas(bmp)
        c.drawColor(GROUND)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val size = cell - 1f
        for (y in 0 until grid.rows) for (x in 0 until grid.cols) {
            val v = grid[x, y]
            if (v == BLACK) continue
            p.color = if (v != 0) v else unlit
            val l = x * cell.toFloat()
            val t = y * cell.toFloat()
            c.drawRoundRect(l, t, l + size, t + size, cell / 4f, cell / 4f, p)
        }
        return bmp
    }

    private val BAYER = intArrayOf(0, 8, 2, 10, 12, 4, 14, 6, 3, 11, 1, 9, 15, 7, 13, 5)

    /**
     * RGB_565 keeps 5 bits of red and blue and 6 of green, so soft gradients (the heat) would
     * band. A 4x4 ordered dither spreads the rounding into a fine, even texture instead.
     */
    internal fun dither565(px: IntArray, w: Int) {
        for (i in px.indices) {
            val b = BAYER[((i / w) and 3) * 4 + ((i % w) and 3)] - 8 // -8..7
            val c = px[i]
            fun ch(v: Int, step: Int) = (v + b * step / 16).coerceIn(0, 255)
            px[i] = (0xFF shl 24) or (ch(c shr 16 and 0xFF, 8) shl 16) or (ch(c shr 8 and 0xFF, 4) shl 8) or ch(c and 0xFF, 8)
        }
    }
}
