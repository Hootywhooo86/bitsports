package com.bit128.bitsports.nhl

import org.json.JSONObject

/**
 * A round number a player is closing in on (api.nhle.com milestones/skaters and /goalies).
 * [current] and [target] are career totals: regular season, or playoffs when [playoffs].
 */
data class Milestone(val playerId: Int, val name: String, val team: String, val kind: Kind, val current: Int, val target: Int, val playoffs: Boolean) {
    enum class Kind(val one: String, val many: String, /** Roughly how many a night, to rank the chase. */ val perGame: Double, /** How close counts as "could happen tonight". */ val tonight: Int) {
        GOALS("goal", "goals", 0.3, 1), ASSISTS("assist", "assists", 0.45, 1), POINTS("point", "points", 0.75, 2),
        GAMES("game", "games", 1.0, 1), WINS("win", "wins", 0.5, 1), SHUTOUTS("shutout", "shutouts", 0.06, 1), MINUTES("minute", "minutes", 58.0, 60),
    }

    val left get() = target - current
    /** Worth telling the whole league about, not just his own fans. */
    val big get() = when (kind) {
        Kind.GOALS -> target >= 300
        Kind.ASSISTS -> target >= 500
        Kind.POINTS -> target >= 800
        Kind.GAMES -> target >= 1000
        Kind.WINS -> target >= 300
        Kind.SHUTOUTS -> target >= 40
        Kind.MINUTES -> false
    }

    val tonight get() = left in 1..kind.tonight

    /** "1 assist from 300", or "Next game is number 900". */
    val text get() = when {
        kind == Kind.GAMES && left == 1 -> "Next game is number ${"%,d".format(java.util.Locale.ROOT, target)}"
        else -> "$left ${if (left == 1) kind.one else kind.many} from ${"%,d".format(java.util.Locale.ROOT, target)}"
    } + if (playoffs) " in the playoffs" else ""

    companion object {
        /** [playoffs]: career playoff numbers, only worth showing while the playoffs are on. */
        fun parse(vararg json: String?, playoffs: Boolean = false): List<Milestone> = json.filterNotNull().flatMap { j ->
            val a = JSONObject(j).optJSONArray("data") ?: return@flatMap emptyList()
            (0 until a.length()).mapNotNull { a.optJSONObject(it) }.mapNotNull(::one)
        }.filter { it.left > 0 && it.playoffs == playoffs }.sortedWith(compareBy({ it.left / it.kind.perGame }, { -it.target }, { it.name }))

        private fun one(o: JSONObject): Milestone? {
            val (kind, key) = when (o.optString("milestone")) {
                "Goals" -> Kind.GOALS to "goals"
                "Assists" -> Kind.ASSISTS to "assists"
                "Points" -> Kind.POINTS to "points"
                "Games Played" -> Kind.GAMES to "gamesPlayed"
                "Wins" -> Kind.WINS to "wins"
                "Shutouts" -> Kind.SHUTOUTS to "so"
                "Minutes Played" -> Kind.MINUTES to "toiMinutes"
                else -> return null
            }
            if (!o.has(key) || o.isNull(key)) return null
            return Milestone(
                playerId = o.optInt("playerId"), name = o.optString("playerFullName"), team = o.optString("teamAbbrev"),
                kind = kind, current = o.optInt(key), target = o.optInt("milestoneAmount"), playoffs = o.optInt("gameTypeId") == 3,
            )
        }

        /**
         * Tonight's alert for a game, or null. [dressed] is who's playing (or at least on the
         * roster), so nobody on the long-term injured list gets announced every night.
         */
        fun alert(all: List<Milestone>, teams: Set<String>, dressed: Set<Int>): String? =
            all.filter { it.tonight && it.team in teams && it.playerId in dressed }.distinctBy { it.playerId }.take(3)
                .takeIf { it.isNotEmpty() }?.joinToString("\n") { "${it.name}: ${it.text.replaceFirstChar(Char::lowercase)}" }
    }
}
