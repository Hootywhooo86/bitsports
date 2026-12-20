package com.bit128.bitsports.wear

import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** What the tile shows for one team: a score line, the period and clock, and whether it's live. */
data class TileLine(val score: String, val clock: String, val live: Boolean, val gameId: Long?)

/** Reads api-web.nhle.com's score/now for one team. Pure, so it's tested on the JVM. */
object WearScore {
    val TEAMS = listOf(
        "ANA", "BOS", "BUF", "CGY", "CAR", "CHI", "COL", "CBJ", "DAL", "DET", "EDM", "FLA", "LAK", "MIN", "MTL", "NSH",
        "NJD", "NYI", "NYR", "OTT", "PHI", "PIT", "SJS", "SEA", "STL", "TBL", "TOR", "UTA", "VAN", "VGK", "WSH", "WPG",
    )

    private val TIME = DateTimeFormatter.ofPattern("EEE h:mm a", Locale.US)

    private fun periodLabel(n: Int, type: String) = when {
        type == "SO" -> "SO"
        type == "OT" || n > 3 -> if (n <= 4) "OT" else "${n - 3}OT"
        n == 1 -> "1ST"; n == 2 -> "2ND"; n == 3 -> "3RD"
        else -> "${n}TH"
    }

    /** The team's game in [scoreNow], or null if it isn't playing on that day. */
    fun line(scoreNow: String, team: String, zone: ZoneId = ZoneId.systemDefault()): TileLine? {
        val games = JSONObject(scoreNow).optJSONArray("games") ?: return null
        for (i in 0 until games.length()) {
            val g = games.getJSONObject(i)
            val away = g.optJSONObject("awayTeam") ?: continue
            val home = g.optJSONObject("homeTeam") ?: continue
            val a = away.optString("abbrev"); val h = home.optString("abbrev")
            if (team != a && team != h) continue
            val state = g.optString("gameState")
            val pd = g.optJSONObject("periodDescriptor")
            val period = periodLabel(pd?.optInt("number", 0) ?: 0, pd?.optString("periodType", "REG") ?: "REG")
            val clock = g.optJSONObject("clock")
            return when (state) {
                "LIVE", "CRIT" -> TileLine(
                    "$a ${away.optInt("score")}–${home.optInt("score")} $h",
                    if (clock?.optBoolean("inIntermission") == true) "INT · $period" else "$period · ${clock?.optString("timeRemaining").orEmpty()}",
                    live = true, gameId = g.optLong("id"),
                )
                "OFF", "FINAL" -> TileLine(
                    "$a ${away.optInt("score")}–${home.optInt("score")} $h",
                    if (period == "3RD") "FINAL" else "FINAL/$period",
                    live = false, gameId = g.optLong("id"),
                )
                else -> {
                    val start = runCatching { Instant.parse(g.optString("startTimeUTC")) }.getOrNull()
                    TileLine("$a @ $h", start?.let { TIME.format(it.atZone(zone)).uppercase(Locale.US) } ?: "TODAY", live = false, gameId = g.optLong("id"))
                }
            }
        }
        return null
    }
}
