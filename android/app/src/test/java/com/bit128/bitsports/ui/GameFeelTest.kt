package com.bit128.bitsports.ui

import org.junit.Assert.assertEquals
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

    @Test fun houseLightsDimBeforeAndWarmAfter() {
        assertEquals(HouseLights.DIM, HouseLights.of(live = false, over = false))
        assertEquals(HouseLights.LIVE, HouseLights.of(live = true, over = false))
        assertEquals(HouseLights.FINAL, HouseLights.of(live = false, over = true))
        fun lum(c: Int) = (c shr 16 and 0xFF) + (c shr 8 and 0xFF) + (c and 0xFF)
        assertTrue(lum(HouseLights.DIM.unlit) < lum(HouseLights.LIVE.unlit))
        // Warm: more red than blue.
        assertTrue((HouseLights.FINAL.unlit shr 16 and 0xFF) > (HouseLights.FINAL.unlit and 0xFF))
    }
}
