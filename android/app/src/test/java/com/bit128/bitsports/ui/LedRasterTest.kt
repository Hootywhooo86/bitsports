package com.bit128.bitsports.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LedRasterTest {
    @Test fun textIsDrawnInTheFineFontInsideItsBox() {
        val g = LedGrid(40, 10)
        g.textCenter("EDM", 1, 0xFFFF0000.toInt())
        val img = LedRaster.render(g, 4)
        val red = img.pixels.indices.filter { img.pixels[it] == 0xFFFF0000.toInt() }
        assertTrue(red.isNotEmpty())
        // Every lit pixel sits inside the box the 5x7 letters take: rows 1..7, the run's columns.
        val run = g.runs.single()
        for (i in red) {
            val x = i % img.width; val y = i / img.width
            assertTrue("x $x", x >= run.x * 4 && x < (run.x + run.w) * 4)
            assertTrue("y $y", y >= 4 && y < 8 * 4)
        }
    }

    @Test fun pastedBoardsKeepTheirText() {
        val src = LedGrid(20, 9); src.text("1-0", 1, 1, 0xFFFFFFFF.toInt())
        val out = LedGrid(30, 20); out.addRuns(src, 5, 6)
        assertEquals(6, out.runs.single().x)
        assertEquals(7, out.runs.single().y)
    }

    @Test fun everyBoardCharacterHasAFineGlyph() {
        for (c in "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789:-./+!@'&*#(),%") assertTrue("$c", FineFont.glyph(c) != null)
    }
}
