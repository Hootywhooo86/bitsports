package com.bit128.bitsports.nhl

import com.bit128.bitsports.fixture
import com.bit128.bitsports.ui.EdgeLeds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EdgeTest {
    @Test fun mcdavid() {
        val e = EdgeParser.skater(fixture("edge-skater-8478402.json"))
        assertEquals(38.645, e.topSpeedKmh!!, 1e-6)
        assertEquals(0.9945, e.topSpeedPercentile!!, 1e-6)
        assertEquals(35.4552, e.leagueSpeedKmh!!, 1e-6)
        assertEquals(328, e.bursts)
        assertEquals(136.6172, e.topShotKmh!!, 1e-6)
        assertEquals(0.5754, e.topShotPercentile!!, 1e-6)
        assertEquals(0.47570218, e.offensiveZone!!, 1e-9)
        assertEquals(0.17007121, e.neutralZone!!, 1e-9)
        assertEquals(0.35422661, e.defensiveZone!!, 1e-9)
        assertFalse(e.isEmpty)
    }

    @Test fun missingPiecesAreNull() {
        val e = EdgeParser.skater("{\"player\":{}}")
        assertNull(e.topSpeedKmh)
        assertNull(e.offensiveZone)
        assertTrue(e.isEmpty)
    }

    @Test fun bars() {
        val ink = 0xFFFC4C02.toInt()
        val g = EdgeLeds.percentile(0.75, ink)
        assertEquals(47, (0 until EdgeLeds.COLS).count { g[it, 0] == ink }) // 48 lit, one is the league-middle notch
        val z = EdgeLeds.zones(0.5, 0.2, 0.3, ink)
        assertEquals(31, (0 until EdgeLeds.COLS).count { z[it, 0] == ink })
        assertEquals(0, z[31, 0]) // the gap between zones
        assertTrue(g.touches().isEmpty() && z.touches().isEmpty())
    }
}
