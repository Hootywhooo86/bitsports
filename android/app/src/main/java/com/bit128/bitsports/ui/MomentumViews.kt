package com.bit128.bitsports.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bit128.bitsports.*
import com.bit128.bitsports.alerts.AlertPlanner
import com.bit128.bitsports.alerts.LiveUpdate
import com.bit128.bitsports.nhl.Chances
import com.bit128.bitsports.nhl.Game
import com.bit128.bitsports.nhl.GameAnalysis
import com.bit128.bitsports.nhl.GameDetail
import com.bit128.bitsports.nhl.Xg
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Attack momentum, minute by minute: who was pushing. Every unblocked shot counts a little and
 * its expected goals count the rest, so a point shot barely moves it and a chance from the slot
 * moves it a lot. Pressure carries over a couple of minutes and fades, like a crowd's noise.
 * Positive = the home team on top, negative = the away team.
 */
data class Momentum(
    /** Game minutes on the chart: regulation plus each overtime reached. */
    val minutes: Int,
    /** First minute of each period, with its label. */
    val periods: List<Pair<Int, String>>,
    /** Net pressure per minute, home minus away, in -1..1 (scaled by the game's biggest swing). */
    val net: List<Double>,
    /** Minutes played so far; bars stop here. */
    val played: Int,
    /** Goals: (minute, scored by the home team). */
    val goals: List<Pair<Int, Boolean>>,
) {
    companion object {
        /** Every shot attempt that reaches the net or misses counts this much on top of its xG. */
        const val BASE = 0.05
        /** How much of a minute's pressure is still felt one minute later. */
        const val CARRY = 0.55
        private const val SPAN = 3

        fun of(d: GameDetail): Momentum {
            val goals = GameAnalysis.goals(d)
            val live = LiveUpdate.model(d, goals)
            val lengths = live.segments
            val minutes = lengths.sum() / 60
            val periodStart = lengths.runningFold(0) { a, b -> a + b }.dropLast(1)
            val periods = periodStart.mapIndexed { i, s ->
                val p = i + 1
                s / 60 to AlertPlanner.periodLabel(p, if (p > 3) "OT" else "REG").uppercase()
            }
            fun minuteOf(period: Int, second: Int) =
                ((periodStart.getOrElse(period - 1) { 0 } + second) / 60).coerceIn(0, minutes - 1)

            val home = DoubleArray(minutes); val away = DoubleArray(minutes)
            Xg.shots(d).forEach { s ->
                val m = minuteOf(s.period, s.second)
                if (s.home) home[m] += BASE + s.xg else away[m] += BASE + s.xg
            }
            val raw = (0 until minutes).map { m ->
                (0 until SPAN).sumOf { k -> if (m - k < 0) 0.0 else (home[m - k] - away[m - k]) * CARRY.pow(k) }
            }
            val played = ((live.progress + 59) / 60).coerceIn(0, minutes)
            val top = raw.take(played).maxOfOrNull { abs(it) }?.coerceAtLeast(0.25) ?: 1.0
            val goalMarks = goals.map { g ->
                minuteOf(g.period, com.bit128.bitsports.nhl.NhlExtrasParser.seconds(g.timeInPeriod) ?: 0) to (g.teamAbbrev == d.game.home.abbrev)
            }
            return Momentum(minutes, periods, raw.mapIndexed { m, v -> if (m < played) (v / top).coerceIn(-1.0, 1.0) else 0.0 }, played, goalMarks)
        }
    }
}

object MomentumLeds {
    /** Rows of bar each way from the middle line. */
    const val BAR = 12
    private const val AXIS = 0xFF3A3A3A.toInt()
    private const val GRID = 0xFF2A2A2A.toInt()
    private const val LABEL = 0xFF8A8F98.toInt()

    /** Columns: one bar and one gap per minute, plus an edge. */
    fun cols(m: Momentum) = m.minutes * 2 + 1

    /**
     * The chart: home bars up from the middle in [homeInk], away bars down in [awayInk], gold
     * marks above (home) or below (away) at each goal, dotted lines between periods and the
     * period names underneath.
     */
    fun board(m: Momentum, awayInk: Int, homeInk: Int): LedGrid {
        val mid = BAR + 1
        val barBottom = mid + BAR + 1 // the away goal row
        val labelTop = barBottom + 2
        val g = LedGrid(cols(m), labelTop + PixelFont.H)
        g.shape()
        for (x in 0 until g.cols step 2) g.put(x, mid, AXIS)
        m.periods.drop(1).forEach { (start, _) -> for (y in 0..barBottom step 2) g.put(start * 2, y, GRID) }
        g.shape()
        m.net.forEachIndexed { i, v ->
            val h = (abs(v) * BAR).roundToInt()
            val x = i * 2 + 1
            val ink = if (v >= 0) homeInk else awayInk
            for (k in 1..h) g.put(x, if (v >= 0) mid - k else mid + k, ink)
        }
        g.shape()
        m.goals.forEach { (minute, home) -> g.put(minute * 2 + 1, if (home) 0 else barBottom, PixelArt.GOLD) }
        // Period names under their stretch of the chart, when there's room.
        val ends = m.periods.map { it.first }.drop(1) + m.minutes
        m.periods.forEachIndexed { i, (start, label) ->
            val w = PixelFont.width(label)
            val left = start * 2 + 1
            val right = ends[i] * 2 - 1
            if (right - left + 1 < w + 2) return@forEachIndexed
            g.text(label, left + (right - left + 1 - w) / 2, labelTop, LABEL)
        }
        return g
    }
}

/** The Stats tab card: attack momentum with each team's side marked. */
@Composable
fun MomentumCard(g: Game, d: GameDetail) {
    val m = remember(d) { Momentum.of(d) }
    if (m.played == 0) return
    val (ai, hi) = TeamInk.pair(g.away.abbrev, g.home.abbrev)
    SectionHead("ATTACK MOMENTUM", "Shots and chances, minute by minute")
    CardBox {
        Column(Modifier.padding(16.dp)) {
            Row {
                Label("▲ ${g.home.abbrev}", color = Color(hi))
                Spacer(Modifier.weight(1f))
                Label("${g.away.abbrev} ▼", color = Color(ai))
            }
            Spacer(Modifier.height(6.dp))
            PixelGrid(remember(m, ai, hi) { MomentumLeds.board(m, ai, hi) })
            Spacer(Modifier.height(8.dp))
            Text("Bar height: shot attempts weighted by expected goals, carried over a couple of minutes. Gold: goals.", style = Type.Caption, color = Dim)
        }
    }
}
