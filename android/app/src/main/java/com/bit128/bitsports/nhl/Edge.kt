package com.bit128.bitsports.nhl

import org.json.JSONObject

/**
 * NHL EDGE puck-and-player tracking for one skater this season (api-web.nhle.com
 * /v1/edge/skater-detail/{id}/now): top skating speed, hardest shot and where he spends his
 * shifts. Percentiles are against every NHL skater (0..1).
 */
data class EdgeSkater(
    val topSpeedKmh: Double?,
    val topSpeedPercentile: Double?,
    val leagueSpeedKmh: Double?,
    /** Skating bursts over 20 mph (32 km/h). */
    val bursts: Int?,
    val burstsPercentile: Double?,
    val topShotKmh: Double?,
    val topShotPercentile: Double?,
    val leagueShotKmh: Double?,
    /** Share of his time on ice in each zone, at all strengths. */
    val offensiveZone: Double?,
    val neutralZone: Double?,
    val defensiveZone: Double?,
    val offensiveZonePercentile: Double?,
    val leagueOffensiveZone: Double?,
) {
    val isEmpty get() = topSpeedKmh == null && topShotKmh == null && offensiveZone == null
}

/** A goalie's save numbers by where the shot came from. Percentiles are against NHL goalies (0..1). */
data class EdgeGoalie(val ranges: List<Spot>, val areas: List<Spot>) {
    data class Spot(val name: String, val savePct: Double, val percentile: Double, val leaguePct: Double? = null)

    /** Where he gets beaten: his worst spots against the league, only if they're below average. */
    val weak get() = areas.filter { it.percentile < 0.4 && it.savePct < 1.0 }.sortedBy { it.percentile }.take(2)
    val strong get() = areas.filter { it.percentile > 0.6 && it.savePct < 1.0 }.maxByOrNull { it.percentile }
}

/** A team's tracking numbers and where each ranks among the 32. */
data class EdgeTeam(val rows: List<Row>, val offensive: Double?, val neutral: Double?, val defensive: Double?, val zoneRank: Int?) {
    data class Row(val title: String, val value: String, val rank: Int, val who: String? = null)
    val isEmpty get() = rows.isEmpty()
}

object EdgeParser {
    private fun JSONObject.real(k: String): Double? = if (has(k) && !isNull(k)) optDouble(k).takeIf { !it.isNaN() } else null

    private val RANGES = listOf("high" to "In close", "mid" to "Mid-range", "long" to "Long range")
    private val AREAS = mapOf(
        "Crease" to "the crease", "Low Slot" to "the low slot", "High Slot" to "the high slot", "L Circle" to "the left circle", "R Circle" to "the right circle",
        "L Net Side" to "the left side of the net", "R Net Side" to "the right side of the net", "L Point" to "the left point", "R Point" to "the right point",
        "Center Point" to "the middle point", "Outside L" to "the left boards", "Outside R" to "the right boards",
    )

    fun goalie(json: String): EdgeGoalie {
        val o = JSONObject(json)
        fun list(key: String) = o.optJSONArray(key).let { a -> (0 until (a?.length() ?: 0)).mapNotNull { a!!.optJSONObject(it) } }
        fun spot(s: JSONObject, name: String): EdgeGoalie.Spot? {
            return EdgeGoalie.Spot(name, s.real("savePctg") ?: return null, s.real("savePctgPercentile") ?: return null, s.real("savePctgLeagueAvg"))
        }
        val summary = list("shotLocationSummary").associateBy { it.optString("locationCode") }
        return EdgeGoalie(
            ranges = RANGES.mapNotNull { (code, name) -> summary[code]?.let { spot(it, name) } },
            areas = list("shotLocationDetails").mapNotNull { s -> AREAS[s.optString("area")]?.let { spot(s, it) } },
        )
    }

    fun team(json: String): EdgeTeam {
        val o = JSONObject(json)
        val games = o.optJSONObject("team")?.optInt("gamesPlayed") ?: 0
        val shot = o.optJSONObject("shotSpeed"); val skate = o.optJSONObject("skatingSpeed")
        val far = o.optJSONObject("distanceSkated")?.optJSONObject("total"); val zone = o.optJSONObject("zoneTimeDetails")
        fun who(s: JSONObject?) = s?.optJSONObject("overlay")?.optJSONObject("player")?.let { p ->
            listOf("firstName", "lastName").joinToString(" ") { p.optJSONObject(it)?.optString("default").orEmpty() }.trim().ifBlank { null }
        }
        fun row(title: String, s: JSONObject?, key: String, who: String? = null, show: (Double) -> String): EdgeTeam.Row? {
            val v = s?.real(key) ?: return null
            return EdgeTeam.Row(title, show(v), s.optInt("rank").takeIf { it in 1..32 } ?: return null, who)
        }
        val kmh = { v: Double -> "%.1f km/h".format(java.util.Locale.ROOT, v) }
        val top = skate?.optJSONObject("speedMax"); val hard = shot?.optJSONObject("topShotSpeed")
        return EdgeTeam(
            rows = listOfNotNull(
                row("Top skating speed", top, "metric", who(top), kmh),
                row("Bursts over 32 km/h", skate?.optJSONObject("burstsOver20"), "value") { "%,d".format(java.util.Locale.ROOT, it.toInt()) },
                if (games > 0) row("Skated per game", far, "metric") { "%.1f km".format(java.util.Locale.ROOT, it / games) } else null,
                row("Hardest shot", hard, "metric", who(hard), kmh),
                row("Shots over 145 km/h", shot?.optJSONObject("shotAttemptsOver90"), "value") { "${it.toInt()}" },
            ),
            offensive = zone?.real("offensiveZonePctg"), neutral = zone?.real("neutralZonePctg"), defensive = zone?.real("defensiveZonePctg"),
            zoneRank = zone?.optInt("offensiveZoneRank")?.takeIf { it in 1..32 },
        )
    }

    fun skater(json: String): EdgeSkater {
        val o = JSONObject(json)
        fun JSONObject.num(k: String): Double? = if (has(k) && !isNull(k)) optDouble(k).takeIf { !it.isNaN() } else null
        val speed = o.optJSONObject("skatingSpeed")?.optJSONObject("speedMax")
        val bursts = o.optJSONObject("skatingSpeed")?.optJSONObject("burstsOver20")
        val shot = o.optJSONObject("topShotSpeed")
        val zone = o.optJSONObject("zoneTimeDetails")
        return EdgeSkater(
            topSpeedKmh = speed?.num("metric"),
            topSpeedPercentile = speed?.num("percentile"),
            leagueSpeedKmh = speed?.optJSONObject("leagueAvg")?.num("metric"),
            bursts = bursts?.num("value")?.toInt(),
            burstsPercentile = bursts?.num("percentile"),
            topShotKmh = shot?.num("metric"),
            topShotPercentile = shot?.num("percentile"),
            leagueShotKmh = shot?.optJSONObject("leagueAvg")?.num("metric"),
            offensiveZone = zone?.num("offensiveZonePctg"),
            neutralZone = zone?.num("neutralZonePctg"),
            defensiveZone = zone?.num("defensiveZonePctg"),
            offensiveZonePercentile = zone?.num("offensiveZonePercentile"),
            leagueOffensiveZone = zone?.num("offensiveZoneLeagueAvg"),
        )
    }
}
