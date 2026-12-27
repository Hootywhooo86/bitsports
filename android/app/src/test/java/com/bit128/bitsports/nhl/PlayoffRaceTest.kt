package com.bit128.bitsports.nhl

import com.bit128.bitsports.fixture
import org.junit.Assert.*
import org.junit.Test

class PlayoffRaceTest {
    private val rows = NhlLeagueParser.standings(fixture("standings-2026-12-26.json"))
    private val dayBefore = NhlLeagueParser.standings(fixture("standings-2026-12-25.json"))
    private fun race(t: String) = PlayoffRace.of(rows, t)!!

    @Test fun projectedBracketMatchesTheLeaguesOwn() {
        // The NHL's projection, taken the same night as these standings.
        val theirs = Bracket.parse(fixture("bracket-2027-projected.json")).series
        val ours = Bracket.projected(dayBefore)!!.series
        assertEquals(8, ours.size)
        assertEquals(theirs.map { listOf(it.letter, it.top, it.topSeed, it.bottom, it.bottomSeed) }, ours.map { listOf(it.letter, it.top, it.topSeed, it.bottom, it.bottomSeed) })
    }

    @Test fun wildCardsCrossOverToTheBetterDivisionWinner() {
        val b = Bracket.projected(rows)!!
        // Carolina leads the East, so the second wild card (Buffalo) goes there and Tampa Bay to Ottawa.
        assertEquals("CAR" to "BUF", b.at("C")!!.let { it.top to it.bottom })
        assertEquals("OTT" to "TBL", b.at("A")!!.let { it.top to it.bottom })
        // Edmonton leads the West: St. Louis there, Dallas to Minnesota. No Pacific wild card, so 5 Central teams are in.
        assertEquals("EDM" to "STL", b.at("G")!!.let { it.top to it.bottom })
        assertEquals("MIN" to "DAL", b.at("E")!!.let { it.top to it.bottom })
        assertEquals(16, b.series.flatMap { listOf(it.top, it.bottom) }.toSet().size)
        assertEquals(16, rows.count(PlayoffRace::isIn))
    }

    @Test fun noBracketBeforeTheFirstGame() = assertNull(Bracket.projected(rows.map { it.copy(gamesPlayed = 0) }))

    @Test fun outsideTheLine() {
        val bos = race("BOS")
        assertFalse(bos.isIn); assertEquals("BUF", bos.against.abbrev); assertEquals(-4, bos.margin); assertEquals(0, bos.inHand)
        assertEquals(46, bos.gamesLeft); assertEquals(91, bos.pace) // 41 in 38, over 84
        assertEquals(100, bos.target); assertEquals(59, bos.needed) // Buffalo is on pace for 99
    }

    @Test fun insideTheLine() {
        val nyi = race("NYI")
        assertTrue(nyi.isIn); assertEquals("NYR", nyi.against.abbrev); assertEquals(2, nyi.margin); assertEquals(91, nyi.target)
        // San Jose holds third in the Pacific with fewer points than Winnipeg, who are out: only Anaheim can take it.
        val sjs = race("SJS")
        assertTrue(sjs.isIn); assertEquals("ANA", sjs.against.abbrev); assertEquals(4, sjs.margin)
        // And Anaheim's easier way in is San Jose's spot, not the wild card.
        assertEquals("SJS", race("ANA").against.abbrev)
        assertEquals("WPG", race("STL").against.abbrev)
    }

    @Test fun everyTeamGetsARace() = rows.forEach { r ->
        val x = race(r.abbrev)
        assertEquals(PlayoffRace.isIn(r), x.isIn)
        if (x.isIn) assertTrue(r.abbrev, x.margin >= 0) else assertTrue(r.abbrev, x.margin <= 0)
    }

    @Test fun seasonLength() { assertEquals(82, PlayoffRace.seasonGames(20252026)); assertEquals(84, PlayoffRace.seasonGames(20262027)); assertEquals(20262027, rows.first().season) }

    @Test fun rooting() {
        val games = NhlParser.scoreboard(fixture("score-2026-12-26.json"))
        val r = PlayoffRace.rooting(rows, "WSH", games)
        assertTrue(r.none { it.game.away.abbrev == "WSH" || it.game.home.abbrev == "WSH" })
        // Tampa Bay (45) lost in Florida (49): both within eight of Washington (40)? Florida isn't, so cheer for them.
        val tb = r.first { it.game.away.abbrev == "TBL" }
        assertEquals("FLA", tb.cheer); assertEquals(1, tb.result); assertTrue(tb.note.startsWith("TBL 5 points ahead"))
        // Nobody in the West matters to an Eastern team.
        assertTrue(r.none { it.game.home.abbrev == "SJS" || it.game.home.abbrev == "CGY" })
        // Toronto at Montreal went to overtime and Montreal, six up, won.
        assertEquals(-1, r.first { it.game.home.abbrev == "MTL" }.result)
    }

    @Test fun finishedBracket() {
        val b = Bracket.parse(fixture("bracket-2026.json"))
        assertEquals(15, b.series.size); assertFalse(b.projected)
        assertTrue(b.series.all { it.winner != null })
        assertNotNull(b.champion)
        assertEquals(setOf(b.at("M")!!.winner, b.at("N")!!.winner), setOf(b.at("O")!!.top, b.at("O")!!.bottom))
        assertFalse(Bracket.seasonDone(rows))
    }
}
