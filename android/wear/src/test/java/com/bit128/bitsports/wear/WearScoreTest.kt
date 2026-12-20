package com.bit128.bitsports.wear

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.ZoneOffset

class WearScoreTest {
    private fun feed(state: String, period: Int, type: String, clock: String, intermission: Boolean = false) = """
        {"games":[{"id":2026020148,"gameState":"$state","startTimeUTC":"2026-10-21T01:00:00Z",
          "awayTeam":{"abbrev":"MIN","score":3},"homeTeam":{"abbrev":"EDM","score":4},
          "periodDescriptor":{"number":$period,"periodType":"$type"},
          "clock":{"timeRemaining":"$clock","inIntermission":$intermission}}]}
    """.trimIndent()

    @Test fun live() {
        val l = WearScore.line(feed("LIVE", 2, "REG", "08:41"), "EDM")!!
        assertEquals("MIN 3–4 EDM", l.score)
        assertEquals("2ND · 08:41", l.clock)
        assertEquals(true, l.live)
        assertEquals("INT · 1ST", WearScore.line(feed("LIVE", 1, "REG", "17:00", intermission = true), "MIN")!!.clock)
    }

    @Test fun finals() {
        assertEquals("FINAL", WearScore.line(feed("OFF", 3, "REG", "00:00"), "EDM")!!.clock)
        assertEquals("FINAL/OT", WearScore.line(feed("FINAL", 4, "OT", "01:28"), "EDM")!!.clock)
        assertEquals("FINAL/SO", WearScore.line(feed("OFF", 5, "SO", "00:00"), "EDM")!!.clock)
    }

    @Test fun upcoming() {
        val l = WearScore.line(feed("FUT", 0, "REG", "20:00"), "EDM", ZoneOffset.ofHours(-6))!!
        assertEquals("MIN @ EDM", l.score)
        assertEquals("TUE 7:00 PM", l.clock)
    }

    @Test fun notPlaying() {
        assertNull(WearScore.line(feed("LIVE", 2, "REG", "08:41"), "TOR"))
        assertEquals(32, WearScore.TEAMS.toSet().size)
    }
}
