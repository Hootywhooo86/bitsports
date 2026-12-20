package com.bit128.bitsports.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bit128.bitsports.*
import com.bit128.bitsports.nhl.DirectNhlSource
import com.bit128.bitsports.nhl.EdgeSkater
import java.util.Locale
import kotlin.math.roundToInt

/** NHL EDGE bars: each a track of the league from slowest to fastest, filled to where he ranks. */
object EdgeLeds {
    const val COLS = 64
    private const val TRACK = 0xFF262626.toInt()
    private const val MID = 0xFF4A4A4A.toInt()

    /** A percentile bar (0..1): filled in [ink] up to the player's rank, with the league middle marked. */
    fun percentile(p: Double, ink: Int): LedGrid {
        val g = LedGrid(COLS, 4)
        val x = (p.coerceIn(0.0, 1.0) * COLS).roundToInt()
        g.fill(0, 0, COLS, 4, TRACK)
        g.fill(0, 0, x, 4, ink)
        g.fill(COLS / 2, 0, 1, 4, if (x > COLS / 2) HeatMap.blend(0xFF000000.toInt(), ink, 0.55f) else MID)
        return g
    }

    /** Offensive, neutral and defensive zone shares as one split bar, one gap between each. */
    fun zones(oz: Double, nz: Double, dz: Double, ozInk: Int): LedGrid {
        val g = LedGrid(COLS, 4)
        val total = (oz + nz + dz).takeIf { it > 0 } ?: 1.0
        val a = (oz / total * (COLS - 2)).roundToInt()
        val b = (nz / total * (COLS - 2)).roundToInt()
        g.fill(0, 0, a, 4, ozInk)
        g.fill(a + 1, 0, b, 4, 0xFF8A8F98.toInt())
        g.fill(a + b + 2, 0, COLS - a - b - 2, 4, 0xFF4A5060.toInt())
        return g
    }
}

private object EdgeCache {
    val loaded = HashMap<Int, EdgeSkater?>()
}

/** The player's EDGE tracking: top speed, hardest shot and time by zone, or nothing if the NHL has none. */
@Composable
fun EdgeStats(playerId: Int, teamAbbrev: String?) {
    var e by remember(playerId) { mutableStateOf(EdgeCache.loaded[playerId]) }
    var tried by remember(playerId) { mutableStateOf(EdgeCache.loaded.containsKey(playerId)) }
    LaunchedEffect(playerId) {
        if (!tried) {
            val r = DirectNhlSource().edgeSkater(playerId)
            EdgeCache.loaded[playerId] = r
            e = r; tried = true
        }
    }
    val s = e ?: return
    val ink = teamAbbrev?.let { TeamInk.of(it) } ?: PixelArt.GOLD
    fun pct(p: Double?) = p?.let { "top ${(100 - it * 100).roundToInt().coerceAtLeast(1)}%" } ?: ""
    fun kmh(v: Double) = "%.1f km/h".format(Locale.ROOT, v)
    Spacer(Modifier.height(12.dp))
    Label("NHL EDGE · THIS SEASON")
    @Composable fun row(title: String, value: String, note: String, grid: LedGrid) {
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = Muted, fontSize = 12.sp, modifier = Modifier.weight(1f))
            Text(value, color = TextInk, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            if (note.isNotEmpty()) Text("  $note", color = Dim, fontSize = 11.sp)
        }
        Spacer(Modifier.height(4.dp))
        PixelGrid(grid)
    }
    if (s.topSpeedKmh != null && s.topSpeedPercentile != null) {
        row("Top skating speed", kmh(s.topSpeedKmh), pct(s.topSpeedPercentile), remember(s) { EdgeLeds.percentile(s.topSpeedPercentile, ink) })
    }
    if (s.bursts != null && s.burstsPercentile != null) {
        row("Bursts over 32 km/h", "${s.bursts}", pct(s.burstsPercentile), remember(s) { EdgeLeds.percentile(s.burstsPercentile, ink) })
    }
    if (s.topShotKmh != null && s.topShotPercentile != null) {
        row("Hardest shot", kmh(s.topShotKmh), pct(s.topShotPercentile), remember(s) { EdgeLeds.percentile(s.topShotPercentile, ink) })
    }
    if (s.offensiveZone != null && s.neutralZone != null && s.defensiveZone != null) {
        fun share(v: Double) = "${(v * 100).roundToInt()}%"
        row("Zone time · off / neutral / def", "${share(s.offensiveZone)} / ${share(s.neutralZone)} / ${share(s.defensiveZone)}", "",
            remember(s) { EdgeLeds.zones(s.offensiveZone, s.neutralZone, s.defensiveZone, ink) })
    }
    Spacer(Modifier.height(4.dp))
    Text("Bars: where he ranks among NHL skaters; the notch is the league middle.", color = Dim, fontSize = 11.sp)
}
