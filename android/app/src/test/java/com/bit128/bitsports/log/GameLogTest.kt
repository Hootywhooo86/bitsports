package com.bit128.bitsports.log

import com.bit128.bitsports.nhl.NhlSeasonParser
import com.bit128.bitsports.nhl.TeamLine
import com.bit128.bitsports.nhl.Clock
import com.bit128.bitsports.nhl.Game
import com.bit128.bitsports.nhl.GameState
import com.bit128.bitsports.sports.EspnParser
import com.bit128.bitsports.sports.Leagues
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset

class GameLogTest {
    private fun g(id: Int, day: String, a: String, aS: Int?, h: String, hS: Int?, ending: String? = "REG", rooting: String? = "EDM",
                  how: How = How.THERE, league: String = "nhl", neutral: Boolean = false) =
        LoggedGame("$league:$id", league, Instant.parse("${day}T02:00:00Z"), LogSide(a, a, aS), LogSide(h, h, hS), ending, "Rink", neutral, how, rooting)

    @Test fun `record counts overtime losses apart, and only games you picked a side in`() {
        val s = LogMath.stats(listOf(
            g(1, "2026-12-01", "CGY", 2, "EDM", 5),
            g(2, "2026-12-03", "EDM", 3, "PHI", 4, "OT"),
            g(3, "2026-12-05", "EDM", 1, "VAN", 4),
            g(4, "2026-12-07", "BOS", 1, "TOR", 2, "SO", rooting = null),
            g(5, "2026-12-30", "CGY", null, "EDM", null, null),
        ))
        assertEquals("1-1-1", s.record)
        assertEquals(5, s.games)
        assertEquals(7 + 7 + 5 + 3, s.goals)
        assertEquals(2, s.overtimes)
        assertEquals(setOf("EDM", "PHI", "VAN", "TOR"), s.rinks)
        assertEquals(1, s.biggestWin!!.id.toInt())
    }

    @Test fun `a soccer draw is a draw, not an overtime loss`() {
        assertEquals(Result.T, g(1, "2026-12-01", "ARS", 1, "MAN", 1, rooting = "ARS", league = "epl").result())
        assertEquals(Result.L, g(1, "2026-12-01", "ARS", 1, "MAN", 2, "OT", rooting = "ARS", league = "epl").result())
    }

    @Test fun `streak runs from the newest game back`() {
        val wins = listOf(g(1, "2026-12-01", "EDM", 0, "CGY", 3), g(2, "2026-12-02", "EDM", 4, "CGY", 3), g(3, "2026-12-03", "EDM", 5, "CGY", 3))
        assertEquals(2, LogMath.stats(wins.shuffled()).streak)
        assertEquals(-1, LogMath.stats(wins.take(1)).streak)
        assertEquals(0, LogMath.stats(emptyList()).streak)
    }

    @Test fun `tv games, neutral ice and teams that moved don't stamp a rink`() {
        val s = LogMath.stats(listOf(
            g(1, "2026-12-01", "EDM", 1, "CGY", 3, how = How.TV),
            g(2, "2026-12-02", "EDM", 1, "WPG", 3, neutral = true),
            g(3, "2012-12-02", "EDM", 1, "ARI", 3),
        ))
        assertTrue(s.rinks.isEmpty())
    }

    @Test fun `points in other sports aren't goals`() {
        val s = LogMath.stats(listOf(g(1, "2026-12-01", "DET", 34, "CHI", 17, league = "nfl", rooting = "DET")))
        assertEquals(0, s.goals)
        assertEquals("1-0", s.record)
        assertNull(s.wildest)
    }

    @Test fun `seasons turn over in the summer`() {
        assertEquals(2026, LogMath.season(g(1, "2027-06-10", "A", 1, "B", 2), ZoneOffset.UTC))
        assertEquals(2026, LogMath.season(g(1, "2026-10-10", "A", 1, "B", 2), ZoneOffset.UTC))
        assertEquals("1999-00", LogMath.seasonLabel(1999))
    }

    @Test fun `the log survives being saved, notes and all, and one bad entry doesn't lose the rest`() {
        val list = listOf(
            g(1, "2026-12-01", "CGY", 2, "EDM", 5).copy(note = "Row 4, \"great\" seats", away = LogSide("CGY", "Calgary", 2, 0xFFC8102E, null)),
            g(2, "2026-12-30", "CGY", null, "EDM", null, null, rooting = null).copy(venue = null),
        )
        assertEquals(list, LogJson.decode(LogJson.encode(list)))
        assertEquals(1, LogJson.decode(LogJson.encode(list.take(1)).dropLast(1) + ",{\"key\":\"x\"}]").size)
        assertEquals(emptyList<LoggedGame>(), LogJson.decode("nonsense"))
    }

    @Test fun `a game logged before it starts fills in later and keeps your choices`() {
        val before = Game(7, GameState.FUT, true, Instant.EPOCH, TeamLine(1, "EDM", null, null), TeamLine(2, "CGY", null, null), null)
        val mine = LogEntries.of(before, venue = "Saddledome").copy(how = How.TV, rooting = "EDM", note = "hi")
        assertFalse(mine.isFinal)
        assertNull(mine.result())
        val after = before.copy(state = GameState.OFF, away = TeamLine(1, "EDM", 2, 30), home = TeamLine(2, "CGY", 3, 30), clock = Clock(4, "OT", "02:49", false, false))
        val done = mine.updatedFrom(LogEntries.of(after))
        assertEquals(Result.OTL, done.result())
        assertEquals(listOf("Saddledome", "hi", How.TV), listOf(done.venue, done.note, done.how))
    }

    @Test fun `a live score is never saved as the final`() {
        val live = Game(7, GameState.LIVE, true, Instant.EPOCH, TeamLine(1, "EDM", 2, 9), TeamLine(2, "CGY", 0, 9), Clock(1, "REG", "10:00", false, true))
        assertNull(LogEntries.of(live).away.score)
        assertFalse(LogEntries.of(live).isFinal)
    }

    private fun espn(detail: String, league: String = "epl") = EspnParser.scoreboard("""{"events":[{"id":"9","date":"2026-12-20T15:00Z","status":{"type":{"state":"post","shortDetail":"$detail"}},
        "competitions":[{"competitors":[{"homeAway":"home","score":"1","team":{"abbreviation":"ARS","displayName":"Arsenal"}},
        {"homeAway":"away","score":"1","team":{"abbreviation":"MAN","displayName":"Man United"}}]}]}]}""", Leagues.byKey(league)!!).single()

    @Test fun `ESPN endings, and postponed games aren't final`() {
        fun ending(s: String) = LogEntries.of(espn(s)).ending
        assertEquals("REG", ending("FT"))
        assertEquals("OT", ending("AET"))
        assertEquals("SO", ending("FT-Pens"))
        assertEquals("OT", ending("Final/OT"))
        assertEquals("OT", ending("Final/2OT"))
        assertEquals("OT", ending("Final/11"))
        assertEquals("REG", ending("Final"))
        assertNull(ending("Postponed"))
        assertFalse(LogEntries.of(espn("Canceled")).isFinal)
        assertTrue(espn("Postponed").isOff)
        assertFalse(espn("Postponed").isOver)
        assertFalse(espn("Postponed").state.hasScore)
    }

    @Test fun `a game more than a week off shows its date`() {
        val today = java.time.LocalDate.parse("2026-12-25")
        fun at(s: String) = com.bit128.bitsports.whenText(Instant.parse(s), ZoneOffset.UTC, today)
        assertEquals("7:00 PM", at("2026-12-25T19:00:00Z"))
        assertEquals("Thu 7:00 PM", at("2026-12-31T19:00:00Z"))
        assertEquals("Jan 1, 7:00 PM", at("2027-01-01T19:00:00Z"))
    }

    @Test fun `navy jerseys stay blue and black ones go grey`() {
        val navy = com.bit128.bitsports.ui.clothColor(androidx.compose.ui.graphics.Color(0xFF041E42))
        assertTrue(navy.blue > 0.5f && navy.blue > navy.red * 3)
        assertEquals(androidx.compose.ui.graphics.Color(0xFF2A2A2A), com.bit128.bitsports.ui.clothColor(androidx.compose.ui.graphics.Color.Black))
    }

    @Test fun `season schedule carries venue, overtime and neutral ice`() {
        val s = NhlSeasonParser.season("""{"games":[{"id":1,"gameType":2,"neutralSite":true,"venue":{"default":"Heritage Classic"},"startTimeUTC":"2023-10-29T23:00:00Z",
            "gameState":"OFF","gameOutcome":{"lastPeriodType":"SO"},"awayTeam":{"id":20,"abbrev":"CGY","score":2},"homeTeam":{"id":22,"abbrev":"EDM","score":3}}]}""")
        val e = LogEntries.of(s.single())
        assertEquals("SO", e.ending)
        assertTrue(e.neutral)
        assertEquals("Heritage Classic", e.venue)
        assertEquals("Edmonton Oilers", e.home.name)
    }
}
