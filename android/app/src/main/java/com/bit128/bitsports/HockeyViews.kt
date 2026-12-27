package com.bit128.bitsports

import com.bit128.bitsports.ui.RankArrow

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bit128.bitsports.alerts.AlertCopy
import com.bit128.bitsports.nhl.LeaderBoard
import com.bit128.bitsports.nhl.NhlTeams
import com.bit128.bitsports.nhl.StandingRow
import com.bit128.bitsports.ui.HockeyBoard
import com.bit128.bitsports.ui.IconLabel
import com.bit128.bitsports.ui.PixelJersey
import com.bit128.bitsports.ui.PixelRule
import com.bit128.bitsports.ui.PixelShape

// Hockey beyond tonight's games: where your teams sit, the standings, and the league leaders.

internal fun ordinal(n: Int) = n.toString() + when {
    n % 100 in 11..13 -> "th"
    n % 10 == 1 -> "st"
    n % 10 == 2 -> "nd"
    n % 10 == 3 -> "rd"
    else -> "th"
}

private fun ledOf(abbrev: String) = Color(com.bit128.bitsports.ui.TeamInk.of(abbrev))

/** One card per NHL team you follow: jersey, place in its division, points and form. */
@Composable
fun YourTeamsCards(vm: BitsportsViewModel) {
    val mine = vm.followedAbbrevs().mapNotNull { vm.standingFor(it) }
    if (mine.isEmpty()) return
    SectionHead("YOUR TEAMS", "Standings")
    CardBox {
        mine.forEachIndexed { i, t ->
            if (i > 0) PixelRule()
            val (c1, c2) = colorsOf(t.abbrev)
            Row(
                Modifier.fillMaxWidth().clickable { vm.sportsLeague = "nhl"; vm.nhlView = 1; vm.tab = Tab.SPORTS }.padding(16.dp, 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PixelJersey(c1, c2, 34.dp)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(AlertCopy.nick(t.abbrev), style = Type.Title, color = TextInk)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${ordinal(t.divisionRank)} in the ${t.division} · ${t.record}", style = Type.BodySmall, color = Muted)
                        vm.rankMoves[t.abbrev]?.let { Spacer(Modifier.width(6.dp)); RankArrow(it) }
                    }
                    Spacer(Modifier.height(6.dp))
                    FormDots(t.l10, ledOf(t.abbrev))
                }
                // A win streak burns: the flame grows a little with every straight win.
                val wins = t.streak?.takeIf { it.startsWith("W") }?.drop(1)?.toIntOrNull() ?: 0
                if (wins >= 2) {
                    StreakFlame(wins)
                    Spacer(Modifier.width(10.dp))
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("${t.points}", style = Type.Score, color = TextInk, fontSize = 36.sp)
                    Label(listOfNotNull("PTS", t.streak).joinToString(" · "))
                }
            }
        }
    }
}

private fun colorsOf(abbrev: String) = HockeyBoard.colors(abbrev).let { Color(it.first) to Color(it.second) }

/** Last ten as W / L / OT pixel blocks, from a "8-1-1" record (order unknown, so wins first). */
@Composable
private fun FormDots(l10: String, color: Color) {
    val (w, l, ot) = l10.split("-").map { it.toIntOrNull() ?: 0 }.let { Triple(it.getOrElse(0) { 0 }, it.getOrElse(1) { 0 }, it.getOrElse(2) { 0 }) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(width = 130.dp, height = 8.dp)) {
            val s = size.height
            val step = s + 5f
            var x = 0f
            repeat(w) { drawRect(color, Offset(x, 0f), Size(s, s)); x += step }
            repeat(ot) { drawRect(color.copy(alpha = 0.35f), Offset(x, 0f), Size(s, s)); drawRect(color, Offset(x, 0f), Size(s, s / 2)); x += step }
            repeat(l) { drawRect(color.copy(alpha = 0.22f), Offset(x, 0f), Size(s, s)); x += step }
        }
        Spacer(Modifier.width(8.dp))
        Text("L10 $l10", style = Type.Caption, color = Dim)
    }
}

/** Division / Wild card / League, with the playoff line drawn where it falls. */
@Composable
fun StandingsView(vm: BitsportsViewModel) {
    val rows = vm.standings
    var mode by remember { mutableIntStateOf(0) }
    if (rows.isEmpty()) {
        CardBox {
            if (vm.leagueError != null) {
                ErrorLine(vm.leagueError!!) { vm.refreshLeague() }
            } else LoadingLine("Loading standings…")
        }
        return
    }
    Segmented(listOf("Division", "Wild card", "League"), mode) { mode = it }
    Spacer(Modifier.height(16.dp))
    val followed = vm.followedAbbrevs()
    val maxPts = rows.maxOf { it.points }.coerceAtLeast(1)
    when (mode) {
        0 -> rows.groupBy { it.division }.toSortedMap(compareBy { DIVISION_ORDER.indexOf(it).let { i -> if (i < 0) 9 else i } })
            .forEach { (div, list) ->
                StandingsTable(div.uppercase(), list.sortedBy { it.divisionRank }, followed, maxPts, lineAfter = 3, moves = vm.rankMoves)
                Spacer(Modifier.height(16.dp))
            }
        1 -> rows.groupBy { it.conference }.toSortedMap().forEach { (conf, list) ->
            // Top three in each division are in; then the two best of the rest.
            list.groupBy { it.division }.toSortedMap(compareBy { DIVISION_ORDER.indexOf(it) }).forEach { (div, d) ->
                StandingsTable(div.uppercase(), d.sortedBy { it.divisionRank }.take(3), followed, maxPts, lineAfter = null, moves = vm.rankMoves)
                Spacer(Modifier.height(10.dp))
            }
            val rest = list.filter { it.divisionRank > 3 }.sortedBy { if (it.wildCardRank > 0) it.wildCardRank else 99 + it.conferenceRank }
            StandingsTable("${conf.uppercase()} WILD CARD", rest, followed, maxPts, lineAfter = 2)
            Spacer(Modifier.height(20.dp))
        }
        else -> StandingsTable("NHL", rows.sortedBy { it.leagueRank }, followed, maxPts, lineAfter = null)
    }
    Text("Points bars are out of the league's best (${maxPts}). Dashes mark the playoff line.", style = Type.Caption, color = Dim)
}

private val DIVISION_ORDER = listOf("Atlantic", "Metropolitan", "Central", "Pacific")

@Composable
private fun StandingsTable(title: String, rows: List<StandingRow>, followed: Set<String>, maxPts: Int, lineAfter: Int?, moves: Map<String, Int> = emptyMap()) {
    val accent = Color(LocalUi.current.accent)
    CardBox {
        Column(Modifier.padding(vertical = 10.dp)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Label(title, color = TextInk)
                Spacer(Modifier.weight(1f))
                Label("GP", color = Dim); Spacer(Modifier.width(34.dp))
                Label("PTS", color = Dim)
            }
            rows.forEachIndexed { i, t ->
                if (lineAfter != null && i == lineAfter) PlayoffLine(accent)
                val mine = t.abbrev in followed
                Row(
                    Modifier.fillMaxWidth().background(if (mine) Card2 else Color.Transparent).padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("${i + 1}", style = Type.Score, color = if (mine) accent else Dim, fontSize = 16.sp, modifier = Modifier.width(20.dp))
                    // Moved since an earlier day: a little arrow shoots up or down.
                    Box(Modifier.width(13.dp)) { moves[t.abbrev]?.let { RankArrow(it) } }
                    Crest(colorsOf(t.abbrev), 16.dp)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            NhlTeams.byAbbrev(t.abbrev)?.nickname ?: t.name, style = Type.Body, color = TextInk,
                            fontWeight = if (mine) FontWeight.Bold else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(4.dp))
                        PointsBar(t.points, maxPts, ledOf(t.abbrev))
                    }
                    Spacer(Modifier.width(10.dp))
                    Text("${t.gamesPlayed}", style = Type.BodySmall, color = Muted, textAlign = TextAlign.End, modifier = Modifier.width(28.dp))
                    Spacer(Modifier.width(12.dp))
                    Text("${t.points}", style = Type.Score, color = TextInk, fontSize = 21.sp, textAlign = TextAlign.End, modifier = Modifier.width(36.dp))
                }
            }
        }
    }
}

/** A dashed pixel line across the table. */
@Composable
private fun PlayoffLine(color: Color) {
    Canvas(Modifier.fillMaxWidth().height(6.dp).padding(horizontal = 16.dp)) {
        val dash = 6f
        var x = 0f
        while (x < size.width) {
            drawRect(color.copy(alpha = 0.6f), Offset(x, size.height / 2 - 1f), Size(dash, 2f))
            x += dash * 2
        }
    }
}

/** Points as a row of up to 32 pixel blocks. */
@Composable
private fun PointsBar(points: Int, max: Int, color: Color) {
    val blocks = 32
    val lit = (points.toFloat() / max * blocks).toInt().coerceIn(if (points > 0) 1 else 0, blocks)
    Canvas(Modifier.fillMaxWidth().height(4.dp)) {
        val gap = 1.5f
        val w = (size.width - gap * (blocks - 1)) / blocks
        for (i in 0 until blocks) {
            drawRect(if (i < lit) color else Unlit, Offset(i * (w + gap), 0f), Size(w, size.height))
        }
    }
}

/** League leaders: skaters and goalies, top five each, tap a board for the top ten. */
@Composable
fun LeadersView(vm: BitsportsViewModel) {
    val boards = vm.leaders
    if (boards.isEmpty()) {
        CardBox {
            if (vm.leagueError != null) {
                ErrorLine(vm.leagueError!!) { vm.refreshLeague() }
            } else LoadingLine("Loading league leaders…")
        }
        return
    }
    val followed = vm.followedAbbrevs()
    var who by remember { mutableIntStateOf(0) }
    Segmented(listOf("Skaters", "Goalies", "Prospects"), who) { who = it }
    Spacer(Modifier.height(16.dp))
    if (who == 2) {
        com.bit128.bitsports.ui.ProspectsView(followed)
        return
    }
    boards.filter { it.goalies == (who == 1) }.forEach { b ->
        LeaderCard(b, followed)
        Spacer(Modifier.height(14.dp))
    }
}

@Composable
private fun LeaderCard(b: LeaderBoard, followed: Set<String>) {
    var open by remember(b.label) { mutableStateOf(false) }
    val accent = Color(LocalUi.current.accent)
    CardBox(Modifier.clip(CardShape).clickable { open = !open }.animateContentSize()) {
        Column(Modifier.padding(vertical = 10.dp)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
                Label(b.label.uppercase(), color = TextInk)
                Spacer(Modifier.weight(1f))
                IconLabel(if (open) "chevron-left" else "chevron-right", if (open) "TOP 10" else "TOP 5", iconAfter = true)
            }
            b.leaders.take(if (open) 10 else 5).forEachIndexed { i, p ->
                val mine = p.team in followed
                Row(
                    Modifier.fillMaxWidth().background(if (mine) Card2 else Color.Transparent).padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("${i + 1}", style = Type.Score, color = if (i == 0) accent else Dim, fontSize = 16.sp, modifier = Modifier.width(24.dp))
                    val (c1, c2) = colorsOf(p.team)
                    Box(
                        Modifier.size(width = 30.dp, height = 22.dp).clip(PixelShape(1)).background(c1),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(p.number?.toString() ?: "", style = Type.Score, color = if (c1.luminance() > 0.45f) Color.Black else Color.White, fontSize = 14.sp)
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(p.name, style = Type.Body, color = TextInk, fontWeight = if (i == 0) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${p.team} · ${p.pos}", style = Type.Caption, color = Muted)
                    }
                    Text(p.value, style = Type.Score, color = TextInk, fontSize = if (i == 0) 26.sp else 20.sp)
                }
            }
        }
    }
}

/** A pixel flame for a win streak, taller with each straight win (up to 7). */
@Composable
private fun StreakFlame(wins: Int) {
    val frame = com.bit128.bitsports.ui.goalFrame(loop = true, stepMs = 140)
    val grid = remember(wins, frame) {
        com.bit128.bitsports.ui.LedGrid(9, 14).also { g -> com.bit128.bitsports.ui.PixelArt.flame(g, 1, 13, (4 + wins).coerceAtMost(12), frame, w = 7) }
    }
    Box(Modifier.size(width = 18.dp, height = 28.dp)) { com.bit128.bitsports.ui.PixelGrid(grid) }
}
