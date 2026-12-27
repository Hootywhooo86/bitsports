package com.bit128.bitsports.ui

import com.bit128.bitsports.fixture
import com.bit128.bitsports.nhl.Bracket
import com.bit128.bitsports.nhl.NhlLeagueParser
import org.junit.Assert.assertEquals
import org.junit.Test

class PlayoffLedsTest {
    private val east = listOf("A", "B", "C", "D", "I", "J", "M")
    private val west = listOf("E", "F", "G", "H", "K", "L", "N")

    @Test fun nothingTouchesInTheBracket() {
        val done = Bracket.parse(fixture("bracket-2026.json"))
        val today = Bracket.projected(NhlLeagueParser.standings(fixture("standings-2026-12-26.json")))!!
        for (b in listOf(done, today)) for (l in listOf(east, west)) {
            val everyone = b.series.flatMap { listOfNotNull(it.top, it.bottom) }.toSet()
            assertEquals(emptyList<String>(), PlayoffLeds.conference(b, l, everyone, -1).touches())
        }
        assertEquals(emptyList<String>(), PlayoffLeds.final(done.at("O"), -1).touches())
        assertEquals(emptyList<String>(), PlayoffLeds.final(null, -1).touches())
    }
}
