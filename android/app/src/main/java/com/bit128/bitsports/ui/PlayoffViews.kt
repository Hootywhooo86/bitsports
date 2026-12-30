package com.bit128.bitsports.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bit128.bitsports.*
import com.bit128.bitsports.alerts.AlertCopy
import com.bit128.bitsports.nhl.*
import kotlin.math.abs
import kotlin.math.roundToInt

/** The playoff pictures as LEDs. Pure Kotlin, so the spacing is tested like the scoreboard's. */
object PlayoffLeds {
    const val COLS = 128
    private const val TRACK = 0xFF262626.toInt()
    private const val WIRE = 0xFF4A4A4A.toInt()
    private const val DIM = 0xFF6B6B6B.toInt()
    private const val WHITE = 0xFFFFFFFF.toInt()
    private val COL_X = intArrayOf(4, 51, 98)
    private const val BOX_W = 26

    /** Points now (bright), what the current pace adds (dim), and a white post at the estimated line. */
    fun chase(points: Int, pace: Int, target: Int, ink: Int): LedGrid {
        val g = LedGrid(COLS, 9)
        val max = maxOf(pace, target, points) + 6
        fun x(v: Int) = (v.toFloat() / max * COLS).roundToInt().coerceIn(0, COLS - 1)
        g.fill(0, 2, COLS, 5, TRACK)
        g.fill(0, 2, x(pace), 5, HeatMap.blend(TRACK, ink, 0.4f))
        g.fill(0, 2, x(points), 5, ink)
        g.fill(x(target), 0, 2, 9, WHITE)
        return g
    }

    /** One conference, left to right: four first-round series, two second-round, and the conference final. */
    fun conference(b: Bracket, letters: List<String>, mine: Set<String>, accent: Int): LedGrid {
        val g = LedGrid(COLS, 108)
        val rounds = listOf(letters.take(4), letters.subList(4, 6), letters.subList(6, 7))
        val tops = listOf(listOf(2, 30, 58, 86), listOf(16, 72), listOf(44))
        // Wires first: out of each pair, down to the middle, into the next round.
        for (r in 0..1) tops[r].forEachIndexed { i, y ->
            val from = COL_X[r] + BOX_W + 5
            val mid = from + 6
            val next = tops[r + 1][i / 2] + 9
            val a = y + 9
            g.fill(from, a, mid - from, 1, WIRE)
            g.fill(mid, minOf(a, next), 1, abs(next - a) + 1, WIRE)
            g.fill(mid, next, COL_X[r + 1] - 4 - mid, 1, WIRE)
        }
        rounds.forEachIndexed { r, list ->
            list.forEachIndexed { i, letter -> series(g, b, b.at(letter), COL_X[r], tops[r][i], mine, accent) }
        }
        return g
    }

    private fun series(g: LedGrid, b: Bracket, s: Series?, x: Int, y: Int, mine: Set<String>, accent: Int) {
        for ((i, t) in listOf(Triple(s?.top, s?.topSeed, s?.topWins), Triple(s?.bottom, s?.bottomSeed, s?.bottomWins)).withIndex()) {
            val (team, seed, wins) = t
            val yy = y + i * 11
            if (team == null) { g.fill(x, yy + 3, 17, 1, TRACK); continue }
            val out = s?.winner != null && s.winner != team
            if (team in mine) g.fill(x - 4, yy, 2, 7, accent)
            g.text(team, x, yy, if (out) DIM else TeamInk.of(team))
            // Before it starts, the seed's number (wild cards show W); after, the wins.
            val mark = if (b.projected) (if (seed.orEmpty().startsWith("WC")) "W" else seed.orEmpty().drop(1)) else "$wins"
            g.textRight(mark, x + BOX_W, yy, if (b.projected) DIM else if (out) DIM else WHITE)
        }
    }

    /** The Final: the trophy under the lights with the two sweaters either side, then the score. */
    fun final(s: Series?, accent: Int): LedGrid {
        val art = 56
        val g = LedGrid(COLS, art + 34)
        val a = s?.top; val h = s?.bottom
        val left = a?.let { Art.kitOf(it) }; val right = h?.let { Art.kitOf(it) }
        val won = s?.winner?.let { Art.kitOf(it) }
        Art.draw(g, if (won != null) "rinkroar" else "rink", 0, 0, -8, won ?: Art.kit(accent, 0xFF22283C.toInt()), bottom = art)
        Art.shade(g, .58f, art)
        for (k in -1..1) Art.beam(g, 64 + k * 40, -10, Math.toRadians(90.0 + k * 26), .17, 78, if (k == 0) 0xFFFFE9A8.toInt() else 0xFFBCD8FF.toInt(), .8f, art)
        if (left != null) Art.draw(g, "jersey", 0, 2, 13, if (s.winner == h) Art.visitors else left, bottom = art)
        if (right != null) Art.draw(g, "jersey", 0, 86, 13, if (s.winner == a) Art.visitors else right, flip = true, bottom = art)
        Art.draw(g, "mcup", 0, 48, 12, won ?: Art.visitors, bottom = art)
        g.fill(0, art, COLS, 1, PixelArt.GOLD)
        g.textCenter("STANLEY CUP FINAL", art + 5, accent)
        if (a == null || h == null) {
            g.textCenter("EAST V WEST", art + 21, DIM)
            return g
        }
        g.text(a, 4, art + 17, if (s.winner == h) DIM else TeamInk.of(a), 2)
        g.textRight(h, COLS - 5, art + 17, if (s.winner == a) DIM else TeamInk.of(h), 2)
        g.textCenter("${s.topWins}-${s.bottomWins}", art + 17, WHITE, 2)
        return g
    }
}

/** Sports → NHL → Playoffs: your team's chase, tonight's helpers, and the bracket. */
@Composable
fun PlayoffsView(vm: BitsportsViewModel) {
    val rows = vm.standings
    val b = vm.bracket
    if (rows.isEmpty()) {
        CardBox { vm.leagueError?.let { ErrorLine(it) { vm.refreshLeague() } } ?: LoadingLine("Loading the playoff race…") }
        return
    }
    val mine = vm.followedAbbrevs()
    val chasing = b == null || b.projected
    if (chasing) {
        if (mine.isEmpty()) {
            CardBox { InfoLine("Follow an NHL team in Settings to see its playoff race here.") }
            Spacer(Modifier.height(24.dp))
        }
        mine.sorted().forEach { team ->
            PlayoffRace.of(rows, team)?.let { RaceCard(it) }
            Rooting(vm, PlayoffRace.rooting(rows, team, vm.games), team)
        }
    }
    if (b != null) BracketCard(b, mine)
}

@Composable
private fun RaceCard(r: PlayoffRace.Race) {
    val t = r.team.abbrev
    val ink = TeamInk.of(t)
    val gap = abs(r.margin)
    val points = if (gap == 1) "1 point" else "$gap points"
    SectionHead("PLAYOFF RACE", "${r.gamesLeft} games left")
    CardBox {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Crest(teamName(t), 34.dp)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(AlertCopy.nick(t), style = Type.Title, color = TextInk)
                    Text(
                        when {
                            r.margin == 0 -> "Level with ${r.against.abbrev} at the line"
                            r.isIn -> "$points clear of ${r.against.abbrev}"
                            else -> "$points behind ${r.against.abbrev}"
                        } + when {
                            r.inHand > 0 -> ", with ${r.inHand} ${if (r.inHand == 1) "game" else "games"} in hand"
                            r.inHand < 0 -> ", who have ${-r.inHand} in hand"
                            else -> ""
                        },
                        style = Type.BodySmall, color = Muted,
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column(horizontalAlignment = Alignment.End) {
                    Text(if (r.isIn) "IN" else "OUT", style = Type.Score, color = if (r.isIn) TextInk else Warn, fontSize = 30.sp)
                    Label("TODAY")
                }
            }
            Spacer(Modifier.height(14.dp))
            if (r.team.gamesPlayed < 10) {
                Text("Pace and points needed show after 10 games.", style = Type.Caption, color = Dim)
                return@Column
            }
            PixelGrid(remember(r) { PlayoffLeds.chase(r.team.points, r.pace, r.target, ink) })
            Spacer(Modifier.height(8.dp))
            Row {
                Fact("${r.team.points}", "points now", Modifier.weight(1f))
                Fact("${r.pace}", "on pace for", Modifier.weight(1f))
                Fact("~${r.target}", "should be enough", Modifier.weight(1f))
            }
            Spacer(Modifier.height(10.dp))
            Text(
                if (r.needed == 0) "Already past the number that should be enough."
                else "About ${r.needed} more from ${r.gamesLeft} games: ${(r.neededShare * 100).roundToInt()}% of the points left. They've taken ${(r.team.points * 50.0 / r.team.gamesPlayed).roundToInt()}% so far.",
                style = Type.BodySmall, color = TextInk, lineHeight = 18.sp,
            )
            Spacer(Modifier.height(4.dp))
            Text("An estimate: it assumes the team at the line keeps its pace. White post = that number.", style = Type.Caption, color = Dim)
        }
    }
    Spacer(Modifier.height(24.dp))
}

@Composable
private fun Fact(value: String, label: String, modifier: Modifier) {
    Column(modifier) {
        Text(value, style = Type.Score, color = TextInk, fontSize = 24.sp)
        Text(label, style = Type.Caption, color = Muted)
    }
}

/** The other games that matter to [team], and who to pull for. */
@Composable
private fun Rooting(vm: BitsportsViewModel, list: List<PlayoffRace.Rooting>, team: String) {
    if (list.isEmpty()) return
    val over = list.all { it.game.state.isOver }
    SectionHead("WHO TO CHEER FOR", if (over) "How it went for ${AlertCopy.nick(team)} fans" else "Games that move ${AlertCopy.nick(team)}")
    CardBox {
        list.take(8).forEachIndexed { i, r ->
            if (i > 0) PixelRule()
            Row(Modifier.fillMaxWidth().clickable { vm.openGame(r.game.id) }.padding(16.dp, 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Crest(teamName(r.cheer ?: r.game.home.abbrev), 22.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Go ${AlertCopy.nick(r.cheer ?: r.game.home.abbrev)}", style = Type.Body, color = TextInk, fontWeight = FontWeight.SemiBold)
                    Text(r.note, style = Type.Caption, color = Muted)
                }
                Spacer(Modifier.width(10.dp))
                Column(horizontalAlignment = Alignment.End) {
                    val g = r.game
                    Text(if (g.state.isLive || g.state.isOver) "${g.away.abbrev} ${g.away.score ?: 0}–${g.home.score ?: 0} ${g.home.abbrev}" else "${g.away.abbrev} @ ${g.home.abbrev}",
                        style = Type.Score, color = TextInk, fontSize = 16.sp)
                    when (r.result) {
                        1 -> Label("HELPED", color = Color(LocalUi.current.accent))
                        0 -> Label("THEY GOT A POINT")
                        -1 -> Label("HURT", color = Warn)
                        else -> Label(HockeyBoard.clockText(g))
                    }
                }
            }
        }
    }
    Spacer(Modifier.height(24.dp))
}

@Composable
private fun BracketCard(b: Bracket, mine: Set<String>) {
    val accent = LocalUi.current.accent.toInt()
    SectionHead(if (b.projected) "THE BRACKET" else "STANLEY CUP PLAYOFFS", if (b.projected) "If the season ended today" else b.champion?.let { "${AlertCopy.nick(it)} win the Cup" } ?: "Best of seven")
    for ((name, letters) in listOf("EAST" to listOf("A", "B", "C", "D", "I", "J", "M"), "WEST" to listOf("E", "F", "G", "H", "K", "L", "N"))) {
        CardBox {
            Column(Modifier.padding(12.dp)) {
                Label(name, color = TextInk)
                Spacer(Modifier.height(8.dp))
                PixelGrid(remember(b, mine, accent) { PlayoffLeds.conference(b, letters, mine, accent) })
            }
        }
        Spacer(Modifier.height(12.dp))
    }
    CardBox { Box(Modifier.padding(12.dp)) { PixelGrid(remember(b, accent) { PlayoffLeds.final(b.at("O"), accent) }) } }
    Spacer(Modifier.height(8.dp))
    Text(
        if (b.projected) "Worked out from today's standings. 1, 2, 3 = place in the division, W = wild card." else "Numbers are games won.",
        style = Type.Caption, color = Dim,
    )
}
