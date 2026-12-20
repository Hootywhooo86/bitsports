package com.bit128.bitsports.overlay

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.BitmapDrawable
import android.widget.ImageView
import com.bit128.bitsports.ui.LedGrid
import com.bit128.bitsports.widget.LedBitmaps

/**
 * One bitmap per overlay view, drawn over in place every frame instead of allocating a new one
 * (the overlay redraws ~8 times a second for a whole game). Same pixels as [LedBitmaps.render]:
 * round LEDs on the card's ground, unlit bulbs faintly lit, the smooth board's finer detail.
 * A new bitmap is made only when the board's size changes.
 */
class LedFrameBuffer(private val cell: Int = 4, private val unlit: Int = UNLIT) {
    private companion object {
        const val UNLIT = 0xFF1A1A1A.toInt()
        const val BLACK = 0xFF000000.toInt()
    }

    private var bitmap: Bitmap? = null
    private var canvas: Canvas? = null
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    /** Draws [grid] into the shared bitmap and shows it in [view]. */
    fun show(view: ImageView, grid: LedGrid, dots: Boolean = true) {
        val w = grid.cols * cell
        val h = grid.rows * cell
        var bmp = bitmap
        if (bmp == null || bmp.width != w || bmp.height != h || bmp.isRecycled) {
            bmp = Bitmap.createBitmap(w, h, Bitmap.Config.RGB_565)
            bitmap = bmp
            canvas = Canvas(bmp)
        }
        draw(canvas!!, grid, dots)
        val current = (view.drawable as? BitmapDrawable)?.bitmap
        // Same bitmap already showing: its pixels changed, so just redraw the view.
        if (current === bmp) view.invalidate() else view.setImageBitmap(bmp)
    }

    private fun draw(c: Canvas, grid: LedGrid, dots: Boolean) {
        val p = paint
        c.drawColor(LedBitmaps.GROUND)
        p.isAntiAlias = dots
        val size = if (dots) cell - 1f else cell.toFloat()
        for (y in 0 until grid.rows) for (x in 0 until grid.cols) {
            val v = grid[x, y]
            if (v == BLACK) continue
            p.color = if (v != 0) v else unlit
            val l = x * cell.toFloat()
            val t = y * cell.toFloat()
            if (dots) c.drawRoundRect(l, t, l + size, t + size, cell / 4f, cell / 4f, p)
            else c.drawRect(l, t, l + size, t + size, p)
        }
        grid.detail?.takeIf { !dots }?.let { d ->
            val f = cell.toFloat() / d.scale
            val ox = d.x * cell.toFloat(); val oy = d.y * cell.toFloat()
            p.isAntiAlias = false
            p.color = LedBitmaps.GROUND
            c.drawRect(ox, oy, ox + d.grid.cols * f, oy + d.grid.rows * f, p)
            for (y in 0 until d.grid.rows) for (x in 0 until d.grid.cols) {
                val v = d.grid[x, y]
                if (v == 0 || v == BLACK) continue
                p.color = v
                c.drawRect(ox + x * f, oy + y * f, ox + (x + 1) * f, oy + (y + 1) * f, p)
            }
        }
    }
}
