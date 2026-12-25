package com.bit128.bitsports.log

import com.bit128.bitsports.nhl.Game
import com.bit128.bitsports.nhl.NhlTeams
import com.bit128.bitsports.nhl.ScheduleGame
import com.bit128.bitsports.sports.EspnGame
import com.bit128.bitsports.sports.EspnTeam
import com.bit128.bitsports.sports.Leagues
import com.bit128.bitsports.sports.SportIcon
import java.time.Instant
import java.time.ZoneId

// The game log: the games you went to or watched, and what they add up to. Kept on this device
// like your teams. Everything here is pure, so the maths is tested without a phone.

enum class How { THERE, TV }

data class LogSide(val abbrev: String, val name: String, val score: Int? = null, val color: Long? = null, val altColor: Long? = null)

data class LoggedGame(
    /** "nhl:2026020590" or "epl:401878737": the feed's own id, so a game is only ever logged once. */
    val key: String,
    val league: String,
    val start: Instant,
    val away: LogSide,
    val home: LogSide,
    /** "REG", "OT" or "SO" once it's final; null while it's still to be played. */
    val ending: String? = null,
    val venue: String? = null,
    val neutral: Boolean = false,
    val how: How = How.THERE,
    /** Abbreviation of the team you were pulling for, if you had one. */
    val rooting: String? = null,
    val note: String = "",
) {
    val id: String get() = key.substringAfter(':')
    val isFinal get() = ending != null && away.score != null && home.score != null
    val isNhl get() = league == Leagues.NHL.key

    /** How it went for your side; null when it isn't over or you weren't picking one. */
    fun result(): Result? {
        if (!isFinal) return null
        val (mine, theirs) = when (rooting) {
            away.abbrev -> away.score!! to home.score!!
            home.abbrev -> home.score!! to away.score!!
            else -> return null
        }
        return when {
            mine > theirs -> Result.W
            mine == theirs -> Result.T
            isNhl && ending != "REG" -> Result.OTL
            else -> Result.L
        }
    }

    /** The newer facts from [fresh] (score, ending, venue) with your own choices kept. */
    fun updatedFrom(fresh: LoggedGame) = fresh.copy(
        how = how, rooting = rooting, note = note, venue = fresh.venue ?: venue, neutral = fresh.neutral || neutral,
    )
}

enum class Result { W, L, OTL, T }

object LogEntries {
    fun nhlKey(id: Long) = "${Leagues.NHL.key}:$id"
    fun espnKey(g: EspnGame) = "${g.league.key}:${g.id}"

    fun of(g: Game, venue: String? = null, neutral: Boolean = false, ending: String? = null): LoggedGame {
        fun side(abbrev: String, score: Int?) = LogSide(abbrev, NhlTeams.byAbbrev(abbrev)?.fullName ?: abbrev, score.takeIf { g.state.isOver })
        return LoggedGame(
            key = nhlKey(g.id), league = Leagues.NHL.key, start = g.startUtc,
            away = side(g.away.abbrev, g.away.score), home = side(g.home.abbrev, g.home.score),
            ending = if (g.state.isOver) ending ?: g.clock?.periodType ?: "REG" else null,
            venue = venue, neutral = neutral,
        )
    }

    fun of(s: ScheduleGame) = of(s.game, s.venue, s.neutral, s.lastPeriodType)

    fun of(g: EspnGame): LoggedGame {
        val final = g.isOver
        fun side(t: EspnTeam) = LogSide(t.abbrev, t.name, t.score?.toIntOrNull().takeIf { final }, t.color, t.altColor)
        return LoggedGame(
            key = espnKey(g), league = g.league.key, start = g.start, away = side(g.away), home = side(g.home),
            ending = when {
                !final -> null
                Regex("pens?\\b|/SO", RegexOption.IGNORE_CASE).containsMatchIn(g.status) -> "SO"
                Regex("OT|AET|/1\\d").containsMatchIn(g.status) -> "OT"
                else -> "REG"
            },
            venue = g.venue,
        )
    }
}

data class LogStats(
    val games: Int,
    val there: Int,
    val wins: Int,
    val losses: Int,
    val extra: Int,
    /** Goals in the hockey and soccer games (points in other sports aren't goals). */
    val goals: Int,
    val overtimes: Int,
    /** Home teams whose rink you've been to. */
    val rinks: Set<String>,
    /** + for straight wins, - for straight games without one, newest first. */
    val streak: Int,
    val biggestWin: LoggedGame?,
    val wildest: LoggedGame?,
) {
    val decided get() = wins + losses + extra
    /** "8-2-1", or "8-2" when nothing has gone to overtime or a draw. */
    val record get() = if (extra > 0) "$wins-$losses-$extra" else "$wins-$losses"
}

object LogMath {
    /** The season a game belongs to, named by its first year: "2026" is 2026-27. */
    fun season(g: LoggedGame, zone: ZoneId = ZoneId.systemDefault()): Int =
        g.start.atZone(zone).let { if (it.monthValue >= 8) it.year else it.year - 1 }

    fun seasonLabel(first: Int) = "$first-%02d".format((first + 1) % 100)

    private fun scoresGoals(g: LoggedGame) =
        Leagues.byKey(g.league)?.icon.let { it == SportIcon.PUCK || it == SportIcon.SOCCER }

    fun stats(all: List<LoggedGame>): LogStats {
        val finals = all.filter { it.isFinal }.sortedByDescending { it.start }
        val results = finals.mapNotNull { g -> g.result()?.let { g to it } }
        val first = results.firstOrNull()?.second
        val run = results.takeWhile { (it.second == Result.W) == (first == Result.W) }.size
        fun total(g: LoggedGame) = g.away.score!! + g.home.score!!
        fun margin(g: LoggedGame) = kotlin.math.abs(g.away.score!! - g.home.score!!)
        return LogStats(
            games = all.size,
            there = all.count { it.how == How.THERE },
            wins = results.count { it.second == Result.W },
            losses = results.count { it.second == Result.L },
            extra = results.count { it.second == Result.OTL || it.second == Result.T },
            goals = finals.filter(::scoresGoals).sumOf(::total),
            overtimes = finals.count { it.ending != "REG" },
            rinks = finals.filter { it.isNhl && it.how == How.THERE && !it.neutral }
                .map { it.home.abbrev }.filter { NhlTeams.byAbbrev(it) != null }.toSet(),
            streak = when (first) { null -> 0; Result.W -> run; else -> -run },
            // Goals and points don't compare, so both of these stick to the goal sports.
            biggestWin = results.filter { it.second == Result.W && scoresGoals(it.first) }.map { it.first }.maxByOrNull(::margin),
            wildest = finals.filter(::scoresGoals).maxByOrNull(::total),
        )
    }

    /** A few plain lines to send a friend. */
    fun shareText(s: LogStats): String = listOfNotNull(
        "My game log on bitsports",
        "${s.games} ${if (s.games == 1) "game" else "games"}, ${s.there} in person",
        s.takeIf { it.decided > 0 }?.let { "My team is ${it.record} with me watching" },
        s.takeIf { it.goals > 0 }?.let { "${it.goals} goals seen" },
        s.takeIf { it.rinks.isNotEmpty() }?.let { "${it.rinks.size} of ${NhlTeams.all.size} NHL rinks" },
    ).joinToString("\n")
}
