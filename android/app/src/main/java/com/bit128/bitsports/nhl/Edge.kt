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

object EdgeParser {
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
