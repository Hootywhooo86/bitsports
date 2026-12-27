package com.bit128.bitsports.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bit128.bitsports.*
import com.bit128.bitsports.nhl.*

// The game screen's tallies: faceoffs, hits and turnovers, penalties drawn, tired legs, and a
// goalie's night by strength. The sums live in nhl/GameTallies.kt.

private fun inks(g: Game) = TeamInk.pair(g.away.abbrev, g.home.abbrev).let { Color(it.first) to Color(it.second) }
private fun last(name: String) = name.substringAfter(' ', name)

/** Away number, a label, home number, and the two teams' split under them. */
@Composable
private fun SplitRow(label: String, away: Int, home: Int, inks: Pair<Color, Color>) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("$away", style = Type.Score, color = TextInk, fontSize = 18.sp, modifier = Modifier.width(36.dp))
        Text(label, style = Type.BodySmall, color = Muted, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
        Text("$home", style = Type.Score, color = TextInk, fontSize = 18.sp, textAlign = TextAlign.End, modifier = Modifier.width(36.dp))
    }
    Spacer(Modifier.height(4.dp))
    if (away + home > 0) PixelSplitBar(away.toFloat() / (away + home), inks.first, inks.second)
    else PixelSplitBar(0f, Unlit, Unlit)
}

/** Who's winning the draws: by end of the ice, man against man, and every centre's night. */
@Composable
fun FaceoffCard(g: Game, d: GameDetail) {
    val f = remember(d) { Faceoffs.of(d) }
    if (f.takers.isEmpty()) return
    var all by rememberSaveable(g.id) { mutableStateOf(false) }
    val ink = inks(g)
    Spacer(Modifier.height(32.dp))
    SectionHead("FACEOFF BATTLE", "${g.away.abbrev} ${f.awayWins} – ${f.homeWins} ${g.home.abbrev}")
    CardBox(Modifier.animateContentSize()) {
        Column(Modifier.padding(16.dp)) {
            for ((end, label) in listOf(IceEnd.AWAY to "In ${g.away.abbrev}'s end", IceEnd.NEUTRAL to "Neutral zone", IceEnd.HOME to "In ${g.home.abbrev}'s end")) {
                val (a, h) = f.zones.getValue(end)
                SplitRow(label, a, h, ink)
                Spacer(Modifier.height(12.dp))
            }
            Label("HEAD TO HEAD")
            f.duels.take(if (all) 12 else 4).forEach { u ->
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(last(u.away), style = Type.Body, color = if (u.awayWins > u.homeWins) TextInk else Muted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Text("${u.awayWins} – ${u.homeWins}", style = Type.Score, color = TextInk, fontSize = 18.sp, modifier = Modifier.padding(horizontal = 12.dp))
                    Text(last(u.home), style = Type.Body, color = if (u.homeWins > u.awayWins) TextInk else Muted, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
                }
            }
            Spacer(Modifier.height(14.dp))
            Label("ON THE DOT")
            f.takers.take(if (all) 30 else 4).forEach { t ->
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Crest(teamName(if (t.home) g.home.abbrev else g.away.abbrev), 14.dp)
                    Spacer(Modifier.width(10.dp))
                    Text(last(t.name), style = Type.Body, color = TextInk, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Text("${t.won} of ${t.taken}", style = Type.Caption, color = Muted)
                    Text("${t.pct}%", style = Type.Score, color = TextInk, fontSize = 18.sp, textAlign = TextAlign.End, modifier = Modifier.width(52.dp))
                }
            }
            Spacer(Modifier.height(14.dp))
            PixelButton(if (all) "Show less" else "Every faceoff man", onClick = { all = !all }, height = 40.dp, modifier = Modifier.fillMaxWidth())
        }
    }
}

private val CONTACT = listOf("hit" to "Hits", "giveaway" to "Giveaways", "takeaway" to "Takeaways")

/** Hits, giveaways and takeaways where they happened, both teams, whole game. */
@Composable
fun ContactMapCard(g: Game, d: GameDetail) {
    var what by rememberSaveable(g.id) { mutableIntStateOf(0) }
    val (type, label) = CONTACT[what]
    val marks = remember(d, type) { GameTallies.marks(d, type) }
    val pair = TeamInk.pair(g.away.abbrev, g.home.abbrev)
    SectionHead("HITS AND TURNOVERS", "${g.away.abbrev} ${marks.count { !it.home }} – ${marks.count { it.home }} ${g.home.abbrev}")
    CardBox {
        Column(Modifier.padding(10.dp)) {
            val grid = remember(marks, pair) {
                PixelRink.copy().also { grid ->
                    val fine = PixelRink.render(PixelRink.W * 4, PixelRink.H * 4)
                    marks.forEach { puck(grid, fine, it.x, it.y, if (it.home) pair.second else pair.first, big = true) }
                    grid.detail = LedGrid.Detail(fine, 0, 0, 4)
                }
            }
            PixelGrid(grid)
            Spacer(Modifier.height(10.dp))
            Segmented(CONTACT.map { it.second }, what) { what = it }
            Spacer(Modifier.height(8.dp))
            for (home in listOf(false, true)) {
                val top = marks.filter { it.home == home }.mapNotNull { it.player }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.take(3)
                if (top.isNotEmpty()) Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                    Crest(teamName(if (home) g.home.abbrev else g.away.abbrev), 14.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(top.joinToString("  ·  ") { "${last(it.key)} ${it.value}" }, style = Type.BodySmall, color = TextInk)
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                if (marks.isEmpty()) "No ${label.lowercase()} yet." else "${g.away.abbrev} attacks left · ${g.home.abbrev} attacks right, all game",
                style = Type.Caption, color = Dim,
            )
        }
    }
}

/** Who's earning the power plays. */
@Composable
fun PenaltiesDrawnCard(g: Game, d: GameDetail) {
    val rows = remember(d) { GameTallies.penalties(d) }
    if (rows.isEmpty()) return
    Spacer(Modifier.height(32.dp))
    SectionHead("PENALTIES DRAWN", "Fights and misconducts left out")
    CardBox {
        Column(Modifier.padding(16.dp, 10.dp)) {
            rows.take(8).forEach { p ->
                Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                    Crest(teamName(if (p.home) g.home.abbrev else g.away.abbrev), 14.dp)
                    Spacer(Modifier.width(10.dp))
                    Text(last(p.name), style = Type.Body, color = TextInk, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    if (p.taken > 0) Text("took ${p.taken}", style = Type.Caption, color = Muted)
                    Text("${p.drawn}", style = Type.Score, color = TextInk, fontSize = 20.sp, textAlign = TextAlign.End, modifier = Modifier.width(36.dp))
                }
            }
        }
    }
}

/** Tired players: who's stuck out there now, and who has played the most. */
@Composable
fun LegsCard(g: Game, x: GameExtras) {
    val legs = remember(g, x) { Legs.of(g, x) }
    if (legs.most.isEmpty()) return
    val ink = inks(g)
    @Composable fun row(r: Legs.Row, long: Boolean) = Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(r.number?.let { "#$it" } ?: "", style = Type.Caption, color = if (r.home) ink.second else ink.first, fontWeight = FontWeight.Bold, modifier = Modifier.width(34.dp))
        Text(r.name, style = Type.Body, color = TextInk, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (long) { Label("LONG SHIFT", color = Warn); Spacer(Modifier.width(10.dp)) }
        Text("%d:%02d".format(r.seconds / 60, r.seconds % 60), style = Type.Score, color = if (long) Warn else TextInk, fontSize = 18.sp)
    }
    SectionHead("TIRED LEGS", if (legs.now.isNotEmpty()) "Shift right now, then ice time" else "Ice time tonight")
    CardBox {
        Column(Modifier.padding(16.dp, 12.dp)) {
            if (legs.now.isNotEmpty()) {
                Label("THIS SHIFT")
                legs.now.take(5).forEach { row(it, it.seconds >= Legs.LONG) }
                Spacer(Modifier.height(10.dp))
                Label("MOST ICE TIME")
            }
            legs.most.take(5).forEach { row(it, false) }
            if (legs.now.isEmpty() && g.clock?.inIntermission != true) {
                Spacer(Modifier.height(6.dp))
                Text("The NHL's shift chart is too far behind right now to say who's in a long shift, so this is ice time only.", style = Type.Caption, color = Dim)
            }
        }
    }
    Spacer(Modifier.height(32.dp))
}

/** A goalie's shots by strength tonight. */
@Composable
fun GoalieSplit(gl: GoalieLine, team: String) {
    if (gl.shotsAgainst == 0) return
    Spacer(Modifier.height(12.dp))
    Label("TONIGHT BY STRENGTH")
    for ((label, s) in listOf("Even strength" to gl.even, "Against the power play" to gl.versusPp, "On his own power play" to gl.versusSh)) {
        if (s.shots == 0) continue
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = Type.Caption, color = Muted, modifier = Modifier.weight(1f))
            Text("${s.saves} of ${s.shots}", style = Type.Body, color = TextInk)
            Text("  " + savePct(s.saves.toDouble() / s.shots), style = Type.Caption, color = Dim)
        }
        Spacer(Modifier.height(4.dp))
        PixelSplitBar(s.saves.toFloat() / s.shots, Color(TeamInk.of(team)), Live)
    }
}

internal fun savePct(v: Double) = if (v >= 0.9995) "1.000" else ".%03d".format(Math.round(v * 1000))

/** Players closing in on a round number. [top]: the gap above, drawn only when there's a card. */
@Composable
fun MilestoneCard(list: List<Milestone>, note: String, mine: Set<String> = emptySet(), top: Dp = 24.dp) {
    if (list.isEmpty()) return
    Spacer(Modifier.height(top))
    SectionHead("MILESTONE WATCH", note)
    CardBox {
        list.forEachIndexed { i, m ->
            if (i > 0) PixelRule()
            Column(Modifier.fillMaxWidth().padding(16.dp, 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Crest(teamName(m.team), 24.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(m.name, style = Type.Body, color = TextInk, fontWeight = if (m.team in mine) FontWeight.Bold else FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(m.text, style = Type.BodySmall, color = Muted)
                    }
                    if (m.tonight) Label("NEXT GAME?", color = Color(LocalUi.current.accent))
                }
            }
        }
    }
}
