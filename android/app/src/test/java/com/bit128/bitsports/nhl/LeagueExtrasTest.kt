package com.bit128.bitsports.nhl

import com.bit128.bitsports.fixture
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class LeagueExtrasTest {
    private val miles = Milestone.parse(fixture("milestones-skaters.json"), fixture("milestones-goalies.json"))

    @Test fun milestonesReadTheRightCareerNumber() {
        val ovi = miles.first { it.name == "Alex Ovechkin" }
        assertEquals(1699, ovi.current); assertEquals("1 point from 1,700", ovi.text); assertTrue(ovi.tonight)
        assertEquals("6 assists from 600", miles.first { it.name == "Ryan O'Reilly" }.text)
        assertEquals("6 wins from 250", miles.first { it.name == "Juuse Saros" && it.kind == Milestone.Kind.WINS }.text)
        assertEquals("1 shutout from 30", miles.first { it.name == "Juuse Saros" && it.kind == Milestone.Kind.SHUTOUTS }.text)
        assertEquals("892 minutes from 20,000", miles.first { it.name == "Tristan Jarry" && it.kind == Milestone.Kind.MINUTES }.text)
    }

    @Test fun reachedAndPlayoffMilestonesAreLeftOut() {
        assertTrue(miles.none { it.left <= 0 || it.playoffs })
        assertTrue(miles.none { it.name == "Charlie Lindgren" && it.kind == Milestone.Kind.SHUTOUTS })
        assertTrue(miles.none { it.name == "Filip Forsberg" && it.kind == Milestone.Kind.GAMES })
        val spring = Milestone.parse(fixture("milestones-skaters.json"), playoffs = true)
        assertEquals("3 points from 150 in the playoffs", spring.first { it.name == "Alex Ovechkin" }.text)
    }

    @Test fun gameDayAlertNamesOnlyDressedPlayersWhoCouldDoItTonight() {
        val bouchard = miles.first { it.name == "Evan Bouchard" && it.kind == Milestone.Kind.ASSISTS }
        assertEquals("Evan Bouchard: 1 assist from 300", Milestone.alert(miles, setOf("EDM"), setOf(bouchard.playerId)))
        assertNull(Milestone.alert(miles, setOf("EDM"), emptySet()))
        assertNull(Milestone.alert(miles, setOf("CGY"), setOf(bouchard.playerId)))
    }

    @Test fun onlyRoundCareerNumbersCountAsBig() {
        assertTrue(miles.first { it.name == "Alex Ovechkin" }.big)
        assertFalse(miles.first { it.name == "Matt Savoie" }.big)
    }

    @Test fun rosterIds() = assertTrue(NhlLeagueParser.rosterIds(fixture("roster-EDM.json")).let { it.size in 20..30 && 0 !in it })

    @Test fun prospects() {
        val p = Prospect.parse(fixture("prospects-EDM.json"))
        assertEquals(10, p.size)
        assertEquals(2, p.count { it.pos == "G" }); assertEquals(2, p.count { it.pos == "D" })
        assertTrue(p.all { it.name.contains(" ") && it.age(LocalDate.of(2026, 12, 27)) in 17..26 })
    }

    @Test fun goalieTracking() {
        val g = EdgeParser.goalie(fixture("edge-goalie-8476883.json"))
        assertEquals(listOf("In close", "Mid-range", "Long range"), g.ranges.map { it.name })
        assertTrue(g.ranges.all { it.savePct in 0.5..1.0 && it.percentile in 0.0..1.0 && it.leaguePct != null })
        assertTrue(g.areas.size >= 8)
        assertTrue(g.weak.all { it.percentile < 0.4 })
    }

    @Test fun teamTracking() {
        val t = EdgeParser.team(fixture("edge-team-EDM.json"))
        assertTrue(t.rows.map { it.title }.containsAll(listOf("Top skating speed", "Hardest shot", "Shots over 145 km/h")))
        assertTrue(t.rows.all { it.rank in 1..32 })
        assertEquals("Kasperi Kapanen", t.rows.first().who)
        assertEquals(1.0, t.offensive!! + t.neutral!! + t.defensive!!, 0.01)
    }

    @Test fun everyLeaderBoard() {
        val b = NhlLeagueParser.leaders(fixture("skater-leaders-all.json"), fixture("goalie-leaders-all.json"))
        assertEquals(13, b.size); assertEquals(4, b.count { it.goalies })
        fun top(l: String) = b.first { it.label == l }.leaders.first().value
        assertTrue(top("Ice time per game").matches(Regex("2\\d:\\d\\d")))
        assertTrue(top("Faceoff win %").matches(Regex("\\d\\d\\.\\d")))
        assertTrue(top("Plus-minus").startsWith("+"))
    }
}
