package com.bit128.bitsports.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GameFeelTest {
    @Test fun frameClockCountsWholePeriods() {
        assertEquals(0, PixelClock.frameAt(0, 120))
        assertEquals(0, PixelClock.frameAt(119_999_999, 120))
        assertEquals(1, PixelClock.frameAt(120_000_000, 120))
        assertEquals(25, PixelClock.frameAt(3_000_000_000, 120))
        assertEquals(0, PixelClock.frameAt(-5, 120))
    }

    @Test fun steppedEasingMovesInHardSteps() {
        val e = PixelClock.stepped(4)
        assertEquals(0f, e.transform(0.1f), 0f)
        assertEquals(0.25f, e.transform(0.3f), 0f)
        assertEquals(0.75f, e.transform(0.99f), 0f)
        assertEquals(1f, e.transform(1f), 0f)
    }

    @Test fun slapshotOnlyRebuildsPerStickPosition() {
        assertEquals(Slapshot.quantise(0.50f), Slapshot.quantise(0.51f))
        assertEquals(0, Slapshot.quantise(-1f))
        assertEquals(Slapshot.STEPS, Slapshot.quantise(1.7f))
    }

    @Test fun crowdFillsTheStandsAndThinsAfterTheFinal() {
        val ink = 0xFFFF6600.toInt()
        val live = Crowd.build(200, ink, HouseLights.LIVE)
        val final = Crowd.build(200, ink, HouseLights.FINAL)
        assertEquals(Crowd.COLS, live.cols)
        assertTrue(live.cells.count { it != 0 } > final.cells.count { it != 0 })
    }

    @Test fun theWaveGoesRoundThenRests() {
        assertNotNull(Crowd.waveAt(10))
        assertNull(Crowd.waveAt(Crowd.WAVE_EVERY - 1))
        // While the wave passes, fans stand up into the top rows.
        val crest = (0 until Crowd.WAVE_EVERY).first { Crowd.waveAt(it)?.let { x -> x in 20..100 } == true }
        val waving = Crowd.build(crest, HockeyBoard.WHITE, HouseLights.LIVE)
        val seated = Crowd.build(Crowd.WAVE_EVERY - 1, HockeyBoard.WHITE, HouseLights.LIVE)
        assertTrue((0 until Crowd.COLS).any { waving[it, 0] != 0 })
        assertFalse((0 until Crowd.COLS).any { seated[it, 0] != 0 })
    }

    @Test fun houseLightsDimBeforeAndWarmAfter() {
        assertEquals(HouseLights.DIM, HouseLights.of(live = false, over = false))
        assertEquals(HouseLights.LIVE, HouseLights.of(live = true, over = false))
        assertEquals(HouseLights.FINAL, HouseLights.of(live = false, over = true))
        fun lum(c: Int) = (c shr 16 and 0xFF) + (c shr 8 and 0xFF) + (c and 0xFF)
        assertTrue(lum(HouseLights.DIM.unlit) < lum(HouseLights.LIVE.unlit))
        // Warm: more red than blue.
        assertTrue((HouseLights.FINAL.unlit shr 16 and 0xFF) > (HouseLights.FINAL.unlit and 0xFF))
    }

    @Test fun zamboniDrivesBehindTheWords() {
        val board = messageBoardLike()
        val mid = ZamboniPass.overlay(board, 70)
        // Every lit LED on the board is still there, untouched.
        for (i in board.cells.indices) if (board.cells[i] != 0) assertEquals(board.cells[i], mid.cells[i])
        // And something was added: the Zamboni and its fresh ice.
        assertTrue(mid.cells.count { it != 0 } > board.cells.count { it != 0 })
        // Resting at the end of the cycle, the ice has set and the board is as it was.
        val rested = ZamboniPass.overlay(board, ZamboniPass.cycle(board.cols) - 1)
        assertTrue(rested.cells.count { it != 0 } - board.cells.count { it != 0 } < board.cols)
    }

    private fun messageBoardLike(): LedGrid = LedGrid(HockeyBoard.COLS, HockeyBoard.ROWS).apply {
        textCenter("NO GAMES", 4, HockeyBoard.WHITE)
        sprite(Sprites.PUCK, 62, 40, mapOf('k' to HockeyBoard.MUTED))
    }
}
