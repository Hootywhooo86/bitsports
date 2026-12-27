package com.bit128.bitsports.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.bit128.bitsports.nhl.NhlTeam
import com.bit128.bitsports.nhl.ShotMark
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Shots on the 128-pixel rink. Each team is drawn attacking one end for the whole game (away
 * right, home left), so the map reads as two pressure zones instead of flipping every period.
 */
@Composable
fun ShotMap(shots: List<ShotMark>, away: NhlTeam?, home: NhlTeam?) {
    val grid = remember(shots, away, home) {
        val g = PixelRink.copy()
        val fine = PixelRink.render(PixelRink.W * 4, PixelRink.H * 4)
        val (awayLed, homeLed) = TeamInk.pair(away?.abbrev ?: "", home?.abbrev ?: "")
        for (s in shots.sortedBy { it.isGoal }) { // goals on top
            val right = s.teamAbbrev == away?.abbrev
            val x = if (right) abs(s.x.toFloat()) else -abs(s.x.toFloat())
            // Mirror y with x so a shot from the left circle stays on the left circle.
            val y = if ((s.x < 0) == right) -s.y.toFloat() else s.y.toFloat()
            val (cx, cy) = PixelRink.at(x, y)
            val ink = if (right) awayLed else homeLed
            if (!s.isGoal) { puck(g, fine, x, y, ink); continue }
            HeatMap.goalMark(g, cx, cy, ink)
            val fx = ((x + 100f) / 200f * fine.cols).roundToInt(); val fy = ((42.5f - y) / 85f * fine.rows).roundToInt()
            HeatMap.fineGoal(fine, fx, fy, 2, ink)
        }
        g.detail = LedGrid.Detail(fine, 0, 0, 4)
        g
    }
    PixelGrid(grid)
}

/** One mark at a spot on the ice: a 2x2 LED on [g], and on the smooth rink a round puck ringed dark so overlaps stay readable. */
internal fun puck(g: LedGrid, fine: LedGrid, x: Float, y: Float, ink: Int, big: Boolean = false) {
    val (cx, cy) = PixelRink.at(x, y)
    val s = if (big) 3 else 2
    g.fill(cx, cy, s, s, ink)
    val k = if (big) 1.7f else 1f
    val reach = (4 * k).roundToInt()
    val fx = ((x + 100f) / 200f * fine.cols).roundToInt(); val fy = ((42.5f - y) / 85f * fine.rows).roundToInt()
    for (dy in -reach until reach) for (dx in -reach until reach) {
        val d = ((dx + 0.5f) * (dx + 0.5f) + (dy + 0.5f) * (dy + 0.5f)) / (k * k)
        if (d <= 9.5f) fine.put(fx + dx, fy + dy, ink)
        else if (d <= 16.5f && fine[(fx + dx).coerceIn(0, fine.cols - 1), (fy + dy).coerceIn(0, fine.rows - 1)] != PixelRink.BOARDS) fine.put(fx + dx, fy + dy, PixelRink.OUTSIDE)
    }
}

/**
 * A [LedGrid] as smooth pixel art ([LedRaster]), drawn whole-pixel crisp: rendered at a size
 * close to the screen's, then scaled the last step with filtering so nothing shimmers.
 */
@Composable
fun PixelGrid(grid: LedGrid, modifier: Modifier = Modifier, ground: Int = 0) {
    PixelImage(grid, modifier.fillMaxWidth().aspectRatio(grid.cols.toFloat() / grid.rows), ground)
}

/** Draws [grid] with [LedRaster] into the space given; [reach] (0..1) hides everything right of it (the light-up sweep). */
@Composable
fun PixelImage(grid: LedGrid, modifier: Modifier, ground: Int, reach: Float = 1f) {
    // 8 screen pixels an LED is about a phone's width for 128 LEDs; the font's pixels are then 4.
    val image = remember(grid, ground) {
        val img = LedRaster.render(grid, cell = 8, ground = ground)
        Bitmap.createBitmap(img.pixels, img.width, img.height, Bitmap.Config.ARGB_8888).asImageBitmap()
    }
    Canvas(modifier) {
        val w = size.width.roundToInt(); val h = size.height.roundToInt()
        val shown = (reach.coerceIn(0f, 1f) * image.width).roundToInt()
        if (shown <= 0) return@Canvas
        drawImage(
            image, srcOffset = IntOffset.Zero, srcSize = IntSize(shown, image.height),
            dstOffset = IntOffset.Zero, dstSize = IntSize((w * shown.toFloat() / image.width).roundToInt(), h),
            filterQuality = FilterQuality.Medium,
        )
    }
}
