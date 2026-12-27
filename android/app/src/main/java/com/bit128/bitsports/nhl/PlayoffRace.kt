package com.bit128.bitsports.nhl

import org.json.JSONObject
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * The chase for a playoff spot, worked out from the standings. Top three in each division are in,
 * plus two wild cards per conference. The points a team needs is an estimate: it assumes the team
 * on the line keeps its current pace.
 */
object PlayoffRace {
    /** The season grew from 82 to 84 games in 2026-27. */
    fun seasonGames(season: Int) = if (season >= 20262027) 84 else 82

    data class Race(
        val team: StandingRow,
        val isIn: Boolean,
        /** Points clear of the first team that could knock them out, or behind the spot they'd take (negative). */
        val margin: Int,
        /** That team. */
        val against: StandingRow,
        /** Games in hand on [against] (negative: they've played more). */
        val inHand: Int,
        /** Points at the season's end at today's pace. */
        val pace: Int,
        val gamesLeft: Int,
        /** Estimated points that should get in, and how many more that takes. */
        val target: Int,
        val needed: Int,
    ) {
        /** Share of the points still up for grabs that [needed] takes. */
        val neededShare get() = if (gamesLeft == 0) 0.0 else needed / (gamesLeft * 2.0)
    }

    fun isIn(t: StandingRow) = t.divisionRank in 1..3 || t.wildCardRank in 1..2

    fun pace(t: StandingRow, games: Int) = if (t.gamesPlayed == 0) 0 else (t.points.toDouble() / t.gamesPlayed * games).roundToInt()

    fun of(rows: List<StandingRow>, abbrev: String): Race? {
        val me = rows.firstOrNull { it.abbrev == abbrev && it.gamesPlayed > 0 } ?: return null
        val conf = rows.filter { it.conference == me.conference }
        val division = conf.filter { it.division == me.division }
        val firstOut = conf.firstOrNull { it.wildCardRank == 3 } ?: return null
        val lastWild = conf.firstOrNull { it.wildCardRank == 2 } ?: return null
        val third = division.firstOrNull { it.divisionRank == 3 } ?: return null
        val fourth = division.firstOrNull { it.divisionRank == 4 } ?: return null
        val games = seasonGames(me.season)
        val isIn = isIn(me)
        // Two doors: third in the division, or the second wild card. The easier one is the line.
        val against = when {
            isIn && me.divisionRank <= 3 -> if (fourth.points <= firstOut.points) fourth else firstOut
            isIn -> firstOut
            third.points < lastWild.points -> third
            else -> lastWild
        }
        // Finish above the team outside each door (or, from outside, the team holding it).
        val linePace = if (isIn) (if (me.divisionRank <= 3) minOf(paceOf(fourth, games), paceOf(firstOut, games)) else paceOf(firstOut, games))
            else minOf(paceOf(third, games), paceOf(lastWild, games))
        val target = floor(linePace).toInt() + 1
        return Race(
            team = me, isIn = isIn, margin = me.points - against.points, against = against,
            inHand = against.gamesPlayed - me.gamesPlayed, pace = pace(me, games), gamesLeft = (games - me.gamesPlayed).coerceAtLeast(0),
            target = target, needed = (target - me.points).coerceAtLeast(0),
        )
    }

    private fun paceOf(t: StandingRow, games: Int) = if (t.gamesPlayed == 0) 0.0 else t.points.toDouble() / t.gamesPlayed * games

    /** Another game tonight that matters to your team, and who to pull for ([cheer] null: just no overtime). */
    data class Rooting(val game: Game, val cheer: String?, val note: String, /** 1 went your way, 0 neither, -1 didn't; null until it's over. */ val result: Int?)

    /** Teams within this many points of yours, in your conference, are the ones to watch. */
    const val NEAR = 8

    fun rooting(rows: List<StandingRow>, abbrev: String, games: List<Game>): List<Rooting> {
        val me = rows.firstOrNull { it.abbrev == abbrev } ?: return emptyList()
        val by = rows.associateBy { it.abbrev }
        // From outside, the teams to catch matter; the ones well below don't.
        val below = if (isIn(me)) NEAR else 3
        fun rival(a: String) = by[a]?.takeIf { it.abbrev != me.abbrev && it.conference == me.conference && it.points - me.points in -below..NEAR }
        return games.filter { it.away.abbrev != abbrev && it.home.abbrev != abbrev && it.scheduleOk && (it.id / 10_000) % 100 == 2L }.mapNotNull { g ->
            val a = rival(g.away.abbrev); val h = rival(g.home.abbrev)
            if (a == null && h == null) return@mapNotNull null
            val both = a != null && h != null
            // Two rivals: better the one that's further back wins, and in regulation.
            val threat = if (both) listOf(a!!, h!!).maxWith(compareBy({ it.points }, { -it.gamesPlayed })) else (a ?: h)!!
            val cheer = if (threat.abbrev == g.away.abbrev) g.home.abbrev else g.away.abbrev
            val gap = threat.points - me.points
            val where = when {
                gap > 0 -> "${threat.abbrev} ${pts(gap)} ahead of you"
                gap < 0 -> "${threat.abbrev} ${pts(-gap)} behind you"
                else -> "${threat.abbrev} level with you"
            }
            Rooting(g, cheer, if (both) "$where · both are close, so no overtime" else where, result(g, threat.abbrev, both))
        }.sortedWith(compareBy({ it.game.state.isOver }, { it.game.startUtc }))
    }

    private fun pts(n: Int) = if (n == 1) "1 point" else "$n points"

    private fun result(g: Game, threat: String, both: Boolean): Int? {
        if (!g.state.isOver) return null
        val (t, o) = if (g.away.abbrev == threat) g.away to g.home else g.home to g.away
        val extra = g.clock?.periodType.let { it == "OT" || it == "SO" }
        return when {
            both && extra -> -1
            (t.score ?: 0) > (o.score ?: 0) -> -1
            extra -> 0 // the rival still took a point
            else -> 1
        }
    }
}

/** One playoff series. [top] and [bottom] are null until a round is set. */
data class Series(
    val letter: String, val round: Int, val title: String,
    val top: String?, val topSeed: String, val topWins: Int,
    val bottom: String?, val bottomSeed: String, val bottomWins: Int,
) {
    val winner get() = if (topWins >= 4) top else if (bottomWins >= 4) bottom else null
}

/** [projected]: worked out from today's standings, because the playoffs haven't been set. */
data class Bracket(val series: List<Series>, val projected: Boolean) {
    fun at(letter: String) = series.firstOrNull { it.letter == letter }
    val champion get() = at("O")?.winner

    companion object {
        fun parse(json: String): Bracket {
            val a = JSONObject(json).optJSONArray("series")
            return Bracket((0 until (a?.length() ?: 0)).mapNotNull { a!!.optJSONObject(it) }.map { s ->
                fun team(k: String) = s.optJSONObject(k)?.optString("abbrev")?.takeIf { it.isNotBlank() && it != "TBD" }
                Series(
                    letter = s.optString("seriesLetter"), round = s.optInt("playoffRound"), title = s.optString("seriesTitle"),
                    top = team("topSeedTeam"), topSeed = s.optString("topSeedRankAbbrev"), topWins = s.optInt("topSeedWins"),
                    bottom = team("bottomSeedTeam"), bottomSeed = s.optString("bottomSeedRankAbbrev"), bottomWins = s.optInt("bottomSeedWins"),
                )
            }, projected = false)
        }

        /**
         * If the season ended today. Second plays third inside each division; the conference's better
         * division winner gets the second wild card and the other one the first.
         */
        fun projected(rows: List<StandingRow>): Bracket? {
            if (rows.none { it.gamesPlayed > 0 }) return null
            val out = ArrayList<Series>()
            for ((divisions, letters) in listOf(listOf("Atlantic", "Metropolitan") to "ABCD", listOf("Central", "Pacific") to "EFGH")) {
                val d = divisions.map { n -> rows.filter { it.division == n }.sortedBy { it.divisionRank } }
                if (d.any { it.size < 3 }) return null
                val conf = d[0][0].conference
                val wild = rows.filter { it.conference == conf }.associateBy { it.wildCardRank }
                val best = if (d[0][0].conferenceRank < d[1][0].conferenceRank) 0 else 1
                for (i in 0..1) {
                    val n = if (i == best) 2 else 1
                    val wc = wild[n] ?: return null
                    out += Series("${letters[i * 2]}", 1, "1st Round", d[i][0].abbrev, "D1", 0, wc.abbrev, "WC$n", 0)
                    out += Series("${letters[i * 2 + 1]}", 1, "1st Round", d[i][1].abbrev, "D2", 0, d[i][2].abbrev, "D3", 0)
                }
            }
            return Bracket(out, projected = true)
        }

        /** Once every team has played its schedule, the NHL's own bracket takes over. */
        fun seasonDone(rows: List<StandingRow>) = rows.isNotEmpty() && rows.all { it.gamesPlayed >= PlayoffRace.seasonGames(it.season) }
    }
}
