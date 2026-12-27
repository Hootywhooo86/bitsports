package com.bit128.bitsports.nhl

import org.json.JSONArray
import org.json.JSONObject

// League-wide hockey: standings (standings/now) and stat leaders (skater- and goalie-stats-leaders).

data class StandingRow(
    val abbrev: String,
    val name: String,
    val conference: String,
    val division: String,
    val divisionRank: Int,
    val conferenceRank: Int,
    val leagueRank: Int,
    val wildCardRank: Int,
    val gamesPlayed: Int,
    val wins: Int,
    val losses: Int,
    val otLosses: Int,
    val points: Int,
    val goalDiff: Int,
    val l10: String,
    val streak: String?,
    /** 20262027 for 2026-27. */
    val season: Int = 0,
) {
    val record get() = "$wins-$losses-$otLosses"
}

data class Leader(val name: String, val number: Int?, val team: String, val pos: String, val value: String)

data class LeaderBoard(val label: String, val leaders: List<Leader>, val goalies: Boolean = false)

object NhlLeagueParser {
    fun standings(json: String): List<StandingRow> =
        (JSONObject(json).optJSONArray("standings") ?: JSONArray()).let { a ->
            (0 until a.length()).mapNotNull { a.optJSONObject(it) }.map { t ->
                StandingRow(
                    abbrev = text(t, "teamAbbrev"),
                    name = text(t, "teamName"),
                    conference = t.optString("conferenceName"),
                    division = t.optString("divisionName"),
                    divisionRank = t.optInt("divisionSequence"),
                    conferenceRank = t.optInt("conferenceSequence"),
                    leagueRank = t.optInt("leagueSequence"),
                    wildCardRank = t.optInt("wildcardSequence"),
                    gamesPlayed = t.optInt("gamesPlayed"),
                    wins = t.optInt("wins"),
                    losses = t.optInt("losses"),
                    otLosses = t.optInt("otLosses"),
                    points = t.optInt("points"),
                    goalDiff = t.optInt("goalDifferential"),
                    l10 = "${t.optInt("l10Wins")}-${t.optInt("l10Losses")}-${t.optInt("l10OtLosses")}",
                    streak = t.optString("streakCode").ifBlank { null }?.let { it + t.optInt("streakCount") },
                    season = t.optInt("seasonId"),
                )
            }
        }

    private val SKATER = linkedMapOf(
        "points" to "Points", "goals" to "Goals", "assists" to "Assists", "goalsPp" to "Power-play goals", "goalsSh" to "Shorthanded goals",
        "plusMinus" to "Plus-minus", "toi" to "Ice time per game", "faceoffLeaders" to "Faceoff win %", "penaltyMins" to "Penalty minutes",
    )
    private val GOALIE = linkedMapOf("wins" to "Goalie wins", "savePctg" to "Save %", "goalsAgainstAverage" to "Goals against avg", "shutouts" to "Shutouts")

    fun rosterIds(json: String): Set<Int> = JSONObject(json).let { o ->
        listOf("forwards", "defensemen", "goalies").flatMap { k ->
            val a = o.optJSONArray(k) ?: JSONArray()
            (0 until a.length()).mapNotNull { a.optJSONObject(it)?.optInt("id") }
        }.toSet()
    }

    fun leaders(skaters: String?, goalies: String?): List<LeaderBoard> {
        fun boards(json: String?, cats: Map<String, String>, goalies: Boolean): List<LeaderBoard> {
            val o = json?.let(::JSONObject) ?: return emptyList()
            return cats.mapNotNull { (key, label) ->
                val a = o.optJSONArray(key) ?: return@mapNotNull null
                LeaderBoard(label, (0 until a.length()).mapNotNull { a.optJSONObject(it) }.map { p ->
                    Leader(
                        name = "${text(p, "firstName")} ${text(p, "lastName")}".trim(),
                        number = if (p.has("sweaterNumber")) p.optInt("sweaterNumber") else null,
                        team = p.optString("teamAbbrev"),
                        pos = p.optString("position"),
                        value = value(key, p.opt("value")),
                    )
                }, goalies)
            }
        }
        return boards(skaters, SKATER, false) + boards(goalies, GOALIE, true)
    }

    private fun value(key: String, v: Any?): String {
        val d = (v as? Number)?.toDouble() ?: return v?.toString() ?: "–"
        return when (key) {
            "savePctg" -> ".%03d".format((d * 1000).toInt())
            "goalsAgainstAverage" -> "%.2f".format(d)
            "toi" -> "%d:%02d".format(d.toInt() / 60, d.toInt() % 60)
            "faceoffLeaders" -> "%.1f".format(java.util.Locale.ROOT, d * 100)
            "plusMinus" -> "%+d".format(d.toInt())
            else -> d.toInt().toString()
        }
    }

    private fun text(o: JSONObject, key: String): String =
        o.optJSONObject(key)?.optString("default").orEmpty().ifBlank { o.optString(key).takeIf { !it.startsWith("{") }.orEmpty() }
}
