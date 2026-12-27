package com.bit128.bitsports.nhl

import com.bit128.bitsports.fixture
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

/** Tampa Bay at Florida, December 26, 2026: 50 draws, 38 hits and a lot of penalties. */
class GameTalliesTest {
    private val d = NhlParser.playByPlay(fixture("pbp-2026020601.json"), Instant.EPOCH)
    private fun box() = NhlExtrasParser.extras(null, null, fixture("box-2026020601.json"), fixture("shifts-2026020601.json"))

    @Test fun faceoffsAddUpByTeamZoneAndPlayer() {
        val f = Faceoffs.of(d)
        assertEquals(16, f.awayWins); assertEquals(34, f.homeWins)
        assertEquals(9 to 14, f.zones[IceEnd.AWAY])
        assertEquals(1 to 9, f.zones[IceEnd.NEUTRAL])
        assertEquals(6 to 11, f.zones[IceEnd.HOME])
        assertEquals(20, f.takers.first().taken)
        assertEquals(6, f.takers.first().won)
        assertEquals(30, f.takers.first().pct)
        assertEquals(100, f.takers.sumOf { it.taken })
        assertEquals(50, f.takers.sumOf { it.won })
        assertEquals(9, f.duels.first().met)
        assertTrue(f.duels.first().away.endsWith("Girgensons") && f.duels.first().home.endsWith("Barkov"))
        assertEquals(50, f.duels.sumOf { it.met })
    }

    @Test fun hitsAndTurnoversKeepTheirSide() {
        val hits = GameTallies.marks(d, "hit")
        assertEquals(25, hits.count { it.home }); assertEquals(13, hits.count { !it.home })
        val gives = GameTallies.marks(d, "giveaway")
        assertEquals(12, gives.count { it.home }); assertEquals(21, gives.count { !it.home })
        assertTrue(hits.all { it.player != null })
    }

    @Test fun marksAreTurnedSoTheAwayTeamAlwaysAttacksLeft() {
        var checked = 0
        for (p in d.plays.filter { it.type == "hit" || it.type == "giveaway" }) {
            val end = GameTallies.end(d, p) ?: continue
            val m = GameTallies.marks(d.copy(plays = listOf(p)), p.type).single()
            if (end == IceEnd.HOME) assertTrue(m.x < 0) else if (end == IceEnd.AWAY) assertTrue(m.x > 0)
            checked++
        }
        assertTrue(checked > 60)
    }

    @Test fun penaltiesDrawnSkipFights() {
        val all = GameTallies.penalties(d)
        val fights = d.plays.count { it.type == "penalty" && it.details.optString("descKey") == "fighting" }
        assertTrue(fights > 0)
        assertEquals(d.plays.count { it.type == "penalty" && it.details.has("drawnByPlayerId") && it.details.optString("descKey") != "fighting" && it.details.optInt("duration") < 10 },
            all.sumOf { it.drawn })
        assertTrue(all.first { it.name.endsWith("Luostarinen") }.home)
        assertEquals(2, all.first { it.name.endsWith("Luostarinen") }.drawn)
        assertFalse(all.first { it.name.endsWith("Moser") }.home)
    }

    @Test fun saysWhyPlayStoppedOnlyWhileItIs() {
        val i = d.plays.indexOfFirst { it.type == "stoppage" && it.details.optString("reason") == "icing" }
        val p = d.plays[i]
        val clock = Clock(p.period, p.periodType, "10:00", running = false, inIntermission = false)
        val live = d.copy(plays = d.plays.take(i + 1), game = d.game.copy(state = GameState.LIVE, clock = clock))
        assertEquals("ICING", GameTallies.stoppedFor(live))
        assertNull(GameTallies.stoppedFor(live.copy(game = live.game.copy(clock = clock.copy(running = true)))))
        assertNull(GameTallies.stoppedFor(live.copy(game = live.game.copy(clock = clock.copy(inIntermission = true)))))
        assertNull(GameTallies.stoppedFor(live.copy(plays = d.plays.take(i))))
        assertNull(GameTallies.stoppedFor(d))
    }

    @Test fun everyStopReasonFitsTheBoard() {
        listOf("goalie-stopped-after-sog", "tv-timeout", "icing", "puck-in-netting", "offside", "puck-frozen", "puck-in-crowd", "puck-in-benches", "high-stick",
            "hand-pass", "referee-or-linesman", "visitor-timeout", "player-injury", "home-timeout", "video-review", "chlg-vis-goal-interference", "player-equipment",
            "skater-puck-frozen", "net-dislodged-defensive-skater", "chlg-vis-off-side", "rink-repair", "chlg-hm-off-side", "puck-in-penalty-benches",
            "goalie-puck-frozen-played-from-beyond-center", "ice-problem", "something-the-league-just-made-up").forEach {
            val w = GameTallies.stopWords(it)
            assertTrue("$w is too wide", w.isNotBlank() && com.bit128.bitsports.ui.PixelFont.width(w) <= 124)
        }
        assertEquals("CHALLENGE: OFFSIDE", GameTallies.stopWords("chlg-hm-off-side"))
    }

    @Test fun goalieSavesSplitByStrength() {
        val v = box().away.goalies.first { it.starter }
        assertEquals(SaveSplit(17, 18), v.even)
        assertEquals(SaveSplit(19, 22), v.versusPp)
        assertEquals(SaveSplit(2, 2), v.versusSh)
        assertEquals(v.saves, v.even.saves + v.versusPp.saves + v.versusSh.saves)
    }

    @Test fun longShiftsShowOnlyWhenTheChartIsFresh() {
        val x = box()
        // Ten seconds after the last shift the chart knows about in the second period.
        val period = x.shifts.filter { it.period == 2 && it.end <= 600 }
        val cut = x.shifts.filter { it.period == 1 } + period
        val last = period.maxOf { it.end }
        fun at(sec: Int) = d.game.copy(state = GameState.LIVE, clock = Clock(2, "REG", "%02d:%02d".format((1200 - sec) / 60, (1200 - sec) % 60), running = true, inIntermission = false))
        val fresh = Legs.of(at(last + 10), x.copy(shifts = cut))
        assertTrue(fresh.now.isNotEmpty())
        assertEquals(fresh.now.sortedByDescending { it.seconds }, fresh.now)
        assertTrue(fresh.now.all { it.seconds in 0..300 })
        val stale = Legs.of(at(last + 200), x.copy(shifts = cut))
        assertTrue(stale.now.isEmpty()); assertTrue(stale.behind!! > Legs.FRESH)
        assertTrue(stale.most.first().seconds >= stale.most.last().seconds)
        assertTrue(Legs.of(d.game, x).now.isEmpty())
    }
}
