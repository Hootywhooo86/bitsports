package com.bit128.bitsports.alerts

import com.bit128.bitsports.fixture
import com.bit128.bitsports.nhl.GameDetail
import com.bit128.bitsports.nhl.GameState
import com.bit128.bitsports.nhl.NhlParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

/** Penalty and lead-change alerts, and the spoiler delay's buffer. */
class AlertControlsTest {
    private val full = NhlParser.playByPlay(fixture("pbp-2026020141.json"), Instant.EPOCH)
    private val base = AlertPrefs(pregame = true, goals = true, replays = true, periods = true, recap = true, final = true)
    private fun upTo(i: Int): GameDetail = full.copy(plays = full.plays.take(i + 1), game = full.game.copy(state = GameState.LIVE))
    private val last = full.plays.lastIndex
    /** Watching from puck drop: the first poll has seen the game. */
    private val watching = AlertPlanner.step(WatchState.fresh(full.game.id), upTo(0), base).second

    @Test fun penaltiesAlertOnceEachWhenOn() {
        val prefs = base.copy(penalties = true)
        val (a, s) = AlertPlanner.step(watching, upTo(last), prefs)
        val pens = a.filterIsInstance<Alert.Penalty>()
        assertEquals(11, pens.size)
        assertEquals(pens.map { it.penalty.eventId }.toSet(), s.alertedPenalties)
        assertTrue(AlertPlanner.step(s, upTo(last), prefs).first.none { it is Alert.Penalty })
        // Recorded across a restart.
        assertEquals(s, WatchState.fromJson(s.toJson()))
    }

    @Test fun penaltiesOffOrAlreadyCalledStayQuiet() {
        assertTrue(AlertPlanner.step(watching, upTo(last), base).first.none { it is Alert.Penalty })
        // First look at a game under way: penalties already called are old news.
        val (a, s) = AlertPlanner.step(WatchState.fresh(full.game.id), upTo(last), base.copy(penalties = true))
        assertTrue(a.none { it is Alert.Penalty })
        assertEquals(11, s.alertedPenalties.size)
    }

    @Test fun penaltyWords() {
        val p = AlertPlanner.penalties(full).first()
        assertEquals("SJS", p.teamAbbrev)
        assertEquals(2, p.minutes)
        assertEquals("Minor on Sharks · holding the stick", AlertCopy.penaltyTitle(p))
        assertTrue(AlertCopy.penaltyText(p), AlertCopy.penaltyText(p).contains("2 min · 1st 10:45 · drawn by "))
    }

    @Test fun leadChangesStandInForGoalAlerts() {
        // 1-0, 1-1, 1-2, 1-3, 2-3, 3-3, 4-3 (OT): five goals change who leads, two of them tie it.
        val (a, _) = AlertPlanner.step(watching, upTo(last), base.copy(goals = false, leadChanges = true))
        val lc = a.filterIsInstance<Alert.LeadChange>()
        assertEquals(5, lc.size)
        assertEquals(2, lc.count { it.tied })
        assertTrue(a.none { it is Alert.Goal })
        assertEquals("Sharks tie it 3–3", AlertCopy.leadChangeTitle(lc[3].goal, full.game, lc[3].tied))
        assertEquals("Sharks take the lead 4–3", AlertCopy.leadChangeTitle(lc[4].goal, full.game, lc[4].tied))
        // With goal alerts on, the goal alert already says it.
        assertTrue(AlertPlanner.step(watching, upTo(last), base.copy(leadChanges = true)).first.none { it is Alert.LeadChange })
    }

    @Test fun spoilerBufferHoldsEachPollBack() {
        val b = SpoilerBuffer<String>(30_000)
        b.push(0, "a")
        b.push(20_000, "b")
        assertNull(b.takeDue(29_999))
        assertEquals(1L, b.nextDueInMs(29_999))
        assertEquals("a", b.takeDue(30_000))
        // Only the newest due poll is handed over; older ones are dropped.
        b.push(40_000, "c")
        assertEquals("c", b.takeDue(80_000))
        assertTrue(b.isEmpty)
        assertNull(b.nextDueInMs(80_000))
    }

    @Test fun noDelayPassesStraightThrough() {
        val b = SpoilerBuffer<String>(0)
        b.push(5, "a"); b.push(6, "b")
        assertEquals("b", b.takeDue(6))
        assertTrue(b.isEmpty)
    }

    @Test fun spoilerChoices() {
        assertEquals(listOf(0, 15, 30, 45, 60, 90), AlertControls.SPOILER_DELAYS)
        val c = AlertControls(penalties = true, leadChanges = true)
        assertEquals(true, base.with(c).penalties)
        assertEquals(true, base.with(c).leadChanges)
    }
}
