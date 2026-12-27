package com.bit128.bitsports.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bit128.bitsports.*
import com.bit128.bitsports.nhl.*
import java.time.LocalDate
import kotlin.math.roundToInt

/** What's been loaded this session. A feed that didn't answer isn't kept, so it's asked again next time. */
internal object TrackingStore {
    val goalies = HashMap<Int, EdgeGoalie>()
    val teams = HashMap<String, EdgeTeam>()
    val prospects = HashMap<String, List<Prospect>>()
}

/** [store]'s value for [key], loaded once if it isn't there; the second value is true once trying is over. */
@Composable
private fun <K : Any, V : Any> loaded(store: HashMap<K, V>, key: K, load: suspend () -> V?): Pair<V?, Boolean> {
    var v by remember(key) { mutableStateOf(store[key]) }
    var done by remember(key) { mutableStateOf(v != null) }
    LaunchedEffect(key) {
        if (v == null) {
            v = try { load() } catch (e: java.io.IOException) { null } catch (e: org.json.JSONException) { null }
            v?.let { store[key] = it }
            done = true
        }
    }
    return v to done
}

/** A goalie's season by where the shots come from, and the spots that beat him. */
@Composable
fun GoalieEdge(playerId: Int, team: String) {
    val e = loaded(TrackingStore.goalies, playerId) { DirectNhlSource().edgeGoalie(playerId) }.first ?: return
    val ink = TeamInk.of(team)
    Spacer(Modifier.height(14.dp))
    Label("NHL EDGE · THIS SEASON")
    e.ranges.forEach { s ->
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(s.name, style = Type.Caption, color = Muted, modifier = Modifier.weight(1f))
            Text(savePct(s.savePct), style = Type.Body, color = TextInk)
            s.leaguePct?.let { Text("  league ${savePct(it)}", style = Type.Caption, color = Dim) }
        }
        Spacer(Modifier.height(4.dp))
        PixelGrid(remember(s, ink) { EdgeLeds.percentile(s.percentile, ink) })
    }
    Spacer(Modifier.height(8.dp))
    e.strong?.let { Text("Toughest to beat from ${it.name} (${savePct(it.savePct)})", style = Type.BodySmall, color = TextInk) }
    if (e.weak.isNotEmpty()) Text("Below average from ${e.weak.joinToString(" and ") { "${it.name} (${savePct(it.savePct)})" }}", style = Type.BodySmall, color = TextInk)
    Spacer(Modifier.height(4.dp))
    Text("Bars: where he ranks among NHL goalies; the notch is the league middle.", style = Type.Caption, color = Dim)
}

/** Both teams' skating, shooting and zone time from the NHL's tracking, with ranks out of 32. */
@Composable
fun TeamEdgeCard(g: Game) {
    val source = remember { DirectNhlSource() }
    val a = loaded(TrackingStore.teams, g.away.abbrev) { source.edgeTeam(g.away.abbrev) }.first ?: return
    val h = loaded(TrackingStore.teams, g.home.abbrev) { source.edgeTeam(g.home.abbrev) }.first ?: return
    val (ai, hi) = TeamInk.pair(g.away.abbrev, g.home.abbrev)
    Spacer(Modifier.height(32.dp))
    SectionHead("TEAM TRACKING", "NHL EDGE · season · rank of 32")
    CardBox {
        Column(Modifier.padding(16.dp)) {
            a.rows.forEach { r ->
                val o = h.rows.firstOrNull { it.title == r.title } ?: return@forEach
                Text(r.title, style = Type.BodySmall, color = Muted, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                Row(Modifier.padding(top = 2.dp, bottom = 12.dp)) {
                    for ((i, t) in listOf(r to o, o to r).withIndex()) {
                        val (me, them) = t
                        Column(Modifier.weight(1f), horizontalAlignment = if (i == 0) Alignment.Start else Alignment.End) {
                            Text(me.value, style = Type.Score, color = if (me.rank <= them.rank) TextInk else Muted, fontSize = 18.sp)
                            Text(listOfNotNull(ordinal(me.rank), me.who?.substringAfter(' ')).joinToString(" · "), style = Type.Caption, color = Muted)
                        }
                    }
                }
            }
            for ((t, e, ink) in listOf(Triple(g.away.abbrev, a, ai), Triple(g.home.abbrev, h, hi))) {
                val (oz, nz, dz) = listOf(e.offensive, e.neutral, e.defensive).map { it ?: return@Column }
                fun share(v: Double) = "${(v * 100).roundToInt()}%"
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("$t zone time · off / neutral / def", style = Type.Caption, color = Muted, modifier = Modifier.weight(1f))
                    Text("${share(oz)} / ${share(nz)} / ${share(dz)}", style = Type.BodySmall, color = TextInk)
                }
                Spacer(Modifier.height(4.dp))
                PixelGrid(remember(e, ink) { EdgeLeds.zones(oz, nz, dz, ink) })
                Spacer(Modifier.height(10.dp))
            }
        }
    }
}

private fun posWord(p: String) = when (p) { "C" -> "Centre"; "L" -> "Left wing"; "R" -> "Right wing"; "D" -> "Defense"; "G" -> "Goalie"; else -> p }

/** The kids on the way, for the teams you follow (or any team). */
@Composable
fun ProspectsView(followed: Set<String>) {
    val mine = followed.sorted()
    if (mine.isEmpty()) {
        CardBox { InfoLine("Follow an NHL team in Settings and its prospects show here.") }
        return
    }
    val today = remember { LocalDate.now() }
    mine.forEach { team ->
        val (list, done) = loaded(TrackingStore.prospects, team) { DirectNhlSource().prospects(team).takeIf { it.isNotEmpty() } }
        SectionHead(teamName(team).uppercase(), list?.let { "${it.size} prospects" }.orEmpty())
        CardBox {
            if (list == null) {
                if (done) InfoLine("Couldn't load these prospects. Open this again to retry.") else LoadingLine("Loading prospects…")
            }
            list.orEmpty().forEachIndexed { i, p ->
                if (i > 0) PixelRule()
                Row(Modifier.fillMaxWidth().padding(16.dp, 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(p.name, style = Type.Body, color = TextInk, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(listOfNotNull(posWord(p.pos), p.shoots?.let { (if (p.pos == "G") "catches " else "shoots ") + if (it == "L") "left" else "right" }, p.from).joinToString(" · "),
                            style = Type.Caption, color = Muted)
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(horizontalAlignment = Alignment.End) {
                        p.age(today)?.let { Text("$it", style = Type.Score, color = Color(TeamInk.of(team)), fontSize = 22.sp) }
                        if (p.heightCm != null && p.weightKg != null) Text("${p.heightCm} cm · ${p.weightKg} kg", style = Type.Caption, color = Dim)
                    }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}
