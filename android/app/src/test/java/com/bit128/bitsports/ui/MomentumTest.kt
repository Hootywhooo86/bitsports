package com.bit128.bitsports.ui

import com.bit128.bitsports.fixture
import com.bit128.bitsports.nhl.Clock
import com.bit128.bitsports.nhl.GameDetail
import com.bit128.bitsports.nhl.GameState
import com.bit128.bitsports.nhl.NhlParser
import com.bit128.bitsports.nhl.Xg
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import kotlin.math.abs

class MomentumTest {
    private val full = NhlParser.playByPlay(fixture("pbp-2026020141.json"), Instant.EPOCH)
    private val shootout = NhlParser.playByPlay(fixture("pbp-shootout.json"), Instant.EPOCH)
    private val away = 0xFF00A3AE.toInt()
    private val home = 0xFFD8283C.toInt()

    @Test fun wholeGame() {
        val m = Momentum.of(full)
        assertEquals(65, m.minutes)
        assertEquals(65, m.played)
        assertEquals(listOf(0 to "1ST", 20 to "2ND", 40 to "3RD", 60 to "OT"), m.periods)
        assertEquals(listOf(13 to false, 16 to true, 21 to true, 34 to true, 45 to false, 51 to false, 62 to false), m.goals)
        assertEquals(1.0, m.net.maxOf { abs(it) }, 1e-9)
        assertTrue(m.net.all { it in -1.0..1.0 })
    }

    @Test fun barsFollowTheShots() {
        // A minute where only one side shot leans that side's way.
        val shots = Xg.shots(full)
        val minuteShots = shots.groupBy { ((it.period - 1) * 1200 + it.second) / 60 }
        val m = Momentum.of(full)
        val homeOnly = minuteShots.entries.first { (k, v) -> k > 2 && v.all { it.home } && (minuteShots[k - 1].orEmpty() + minuteShots[k - 2].orEmpty()).all { it.home } }.key
        assertTrue("minute $homeOnly", m.net[homeOnly] > 0)
        val awayOnly = minuteShots.entries.first { (k, v) -> k > 2 && v.none { it.home } && (minuteShots[k - 1].orEmpty() + minuteShots[k - 2].orEmpty()).none { it.home } }.key
        assertTrue("minute $awayOnly", m.net[awayOnly] < 0)
    }

    @Test fun boardDrawsHomeUpAwayDown() {
        val m = Momentum.of(full)
        val g = MomentumLeds.board(m, away, home)
        assertEquals(131, g.cols)
        val mid = MomentumLeds.BAR + 1
        for (x in 0 until g.cols) for (y in 1 until mid) assertTrue(g[x, y] == 0 || g[x, y] == home || g[x, y] == 0xFF2A2A2A.toInt())
        for (x in 0 until g.cols) for (y in mid + 1..mid + MomentumLeds.BAR) assertTrue(g[x, y] == 0 || g[x, y] == away || g[x, y] == 0xFF2A2A2A.toInt())
        // Seven gold goal marks.
        assertEquals(7, g.cells.count { it == PixelArt.GOLD })
    }

    /** As SpacingTest: no letter on the chart touches a bar, line or other letter. */
    @Test fun spacing() {
        val failures = ArrayList<String>()
        fun check(name: String, d: GameDetail) {
            val t = MomentumLeds.board(Momentum.of(d), away, home).touches()
            if (t.isNotEmpty()) failures += "$name: ${t.size} touching, first ${t.first()}"
        }
        check("final OT", full)
        check("shootout", shootout)
        // Every few plays of the game as it was live, clock and all.
        for (i in full.plays.indices step 7) {
            val p = full.plays[i]
            val left = (1200 - (com.bit128.bitsports.nhl.NhlExtrasParser.seconds(p.timeInPeriod) ?: 0)).coerceAtLeast(0)
            val clock = Clock(p.period, p.periodType, "%02d:%02d".format(java.util.Locale.ROOT, left / 60, left % 60), false, true)
            check("live $i", full.copy(plays = full.plays.take(i + 1), game = full.game.copy(state = GameState.LIVE, clock = clock)))
        }
        // Playoff overtimes are full periods: four of them.
        val playoff = full.copy(game = full.game.copy(id = 2026030141, state = GameState.LIVE, clock = Clock(7, "OT", "10:00", false, true)))
        check("playoff 4OT", playoff)
        assertEquals(7 * 20, Momentum.of(playoff).minutes)
        assertTrue(failures.take(15).joinToString("\n"), failures.isEmpty())
    }

    @Test fun beforePuckDropIsEmpty() {
        val pre = full.copy(plays = emptyList(), game = full.game.copy(state = GameState.FUT, clock = null))
        val m = Momentum.of(pre)
        assertEquals(0, m.played)
        assertTrue(m.net.all { it == 0.0 })
        assertTrue(MomentumLeds.board(m, away, home).touches().isEmpty())
    }
}
