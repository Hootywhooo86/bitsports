package com.bit128.bitsports.alerts

import com.bit128.bitsports.fixture
import com.bit128.bitsports.nhl.Clock
import com.bit128.bitsports.nhl.GameAnalysis
import com.bit128.bitsports.nhl.GameState
import com.bit128.bitsports.nhl.NhlParser
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant

class LiveUpdateTest {
    private val full = NhlParser.playByPlay(fixture("pbp-2026020141.json"), Instant.EPOCH)

    @Test fun finalInOvertime() {
        val m = LiveUpdate.model(full, GameAnalysis.goals(full))
        // Three periods and the five-minute regular-season overtime.
        assertEquals(listOf(1200, 1200, 1200, 300), m.segments)
        assertEquals(3900, m.max)
        assertEquals(3900, m.progress)
        assertEquals(listOf(829, 998, 1309, 2043, 2736, 3069, 3733), m.points.map { it.first })
        assertEquals(listOf(false, true, true, true, false, false, false), m.points.map { it.second })
        assertEquals("SJS 4–3 MTL", m.title)
        assertEquals("4–3", m.chip)
    }

    @Test fun midGame() {
        val i = full.plays.indexOfFirst { it.period == 2 && it.timeInPeriod == "14:03" }
        val d = full.copy(plays = full.plays.take(i + 1),
            game = full.game.copy(state = GameState.LIVE, clock = Clock(2, "REG", "05:57", inIntermission = false, running = true)))
        val m = LiveUpdate.model(d, GameAnalysis.goals(d))
        assertEquals(listOf(1200, 1200, 1200), m.segments)
        assertEquals(1200 + 843, m.progress)
        assertEquals(4, m.points.size)
        assertEquals(true, m.text.startsWith("2ND · 05:57"))
    }

    @Test fun intermissionFillsThePeriod() {
        val d = full.copy(plays = full.plays.filter { it.period == 1 },
            game = full.game.copy(state = GameState.LIVE, clock = Clock(1, "REG", "17:30", inIntermission = true, running = false)))
        assertEquals(1200, LiveUpdate.model(d, GameAnalysis.goals(d)).progress)
    }

    @Test fun playoffOvertimeIsAFullPeriod() {
        assertEquals(300, LiveUpdate.periodLength(2026020141, 4))
        assertEquals(1200, LiveUpdate.periodLength(2026030141, 4))
        assertEquals(1200, LiveUpdate.periodLength(2026030141, 2))
    }

    @Test fun shootoutCountsOneOvertime() {
        val so = NhlParser.playByPlay(fixture("pbp-shootout.json"), Instant.EPOCH)
        val m = LiveUpdate.model(so, GameAnalysis.goals(so))
        assertEquals(listOf(1200, 1200, 1200, 300), m.segments)
        assertEquals(m.max, m.progress)
    }
}
