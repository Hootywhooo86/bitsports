package com.bit128.bitsports

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bit128.bitsports.log.How
import com.bit128.bitsports.log.LogEntries
import com.bit128.bitsports.log.LogMath
import com.bit128.bitsports.log.LogSide
import com.bit128.bitsports.log.LogStats
import com.bit128.bitsports.log.LoggedGame
import com.bit128.bitsports.log.Result
import com.bit128.bitsports.nhl.NhlTeams
import com.bit128.bitsports.sports.Leagues
import com.bit128.bitsports.ui.HockeyBoard
import com.bit128.bitsports.ui.IconLabel
import com.bit128.bitsports.ui.LedBoard
import com.bit128.bitsports.ui.LedGrid
import com.bit128.bitsports.ui.PixelButton
import com.bit128.bitsports.ui.PixelButtonFrame
import com.bit128.bitsports.ui.PixelButtonKind
import com.bit128.bitsports.ui.PixelFont
import com.bit128.bitsports.ui.PixelIcon
import com.bit128.bitsports.ui.PixelRule
import com.bit128.bitsports.ui.PixelSheet
import com.bit128.bitsports.ui.PixelTextField
import com.bit128.bitsports.ui.artPixel
import com.bit128.bitsports.ui.ledColor
import com.bit128.bitsports.ui.pixelPanel
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

// The Log tab: every game you went to or watched, as ticket stubs, and what they add up to.

private val STUB_DATE = DateTimeFormatter.ofPattern("EEE MMM d", Locale.US)
private val FULL_DATE = DateTimeFormatter.ofPattern("EEE, MMM d, yyyy", Locale.US)

private fun colorsOf(g: LoggedGame, s: LogSide): Pair<Color, Color> =
    if (g.isNhl) teamColors(s.name) else if (s.color != null) Color(s.color) to Color(s.altColor ?: 0xFF000000) else teamColors(s.name)

private fun shortName(g: LoggedGame, s: LogSide) = if (g.isNhl) NhlTeams.byAbbrev(s.abbrev)?.nickname ?: s.name else s.name

@Composable
fun LogTab(vm: BitsportsViewModel) {
    if (vm.logAdding) { AddGames(vm); return }
    var filter by rememberSaveable { mutableIntStateOf(0) }
    val shown = remember(vm.gameLog, filter) {
        vm.gameLog.filter { filter == 0 || it.how == (if (filter == 1) How.THERE else How.TV) }.sortedByDescending { it.start }
    }
    val stats = remember(shown) { LogMath.stats(shown) }
    val seasons = remember(shown) { shown.groupBy { LogMath.season(it) }.toList().sortedByDescending { it.first } }
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    val ctx = LocalContext.current

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 20.dp, 16.dp, 40.dp)) {
        item("board") {
            CardBox { Column(Modifier.padding(10.dp)) { LedBoard(recordBoard(stats, filter, LocalUi.current.accent.toInt())) } }
            Spacer(Modifier.height(10.dp))
            StatTiles(stats)
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PixelButton("Add past games", { vm.logAdding = true }, Modifier.weight(1f), PixelButtonKind.Filled, icon = "plus", height = 48.dp)
                if (vm.gameLog.isNotEmpty()) PixelButton("Share", {
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, LogMath.shareText(stats))
                    ctx.startActivity(Intent.createChooser(send, null))
                }, icon = "out", height = 48.dp)
            }
            Spacer(Modifier.height(28.dp))
        }
        if (vm.gameLog.isEmpty()) {
            item("empty") {
                CardBox {
                    Box(Modifier.padding(10.dp)) { com.bit128.bitsports.ui.EmptyArt(LocalUi.current.accent.toInt()) }
                    InfoLine("Keep every game you go to or watch. Add old ones above, or open any game and tap “I was there”. Your record, goals and rinks add up here.")
                }
                Spacer(Modifier.height(28.dp))
            }
        }
        if (filter != 2) item("rinks") {
            RinkStamps(stats.rinks)
            Spacer(Modifier.height(32.dp))
        }
        if (vm.gameLog.isNotEmpty()) item("filter") {
            if (stats.biggestWin != null || stats.wildest != null) Highlights(stats) { editing = it.key }
            Segmented(listOf("All", "In person", "On TV"), filter) { filter = it }
            Spacer(Modifier.height(24.dp))
            if (shown.isEmpty()) CardBox { InfoLine(if (filter == 1) "No games in person yet." else "No games on TV yet.") }
        }
        seasons.forEach { (year, games) ->
            item("season$year") {
                SectionHead(LogMath.seasonLabel(year), "${games.size} ${if (games.size == 1) "game" else "games"}")
            }
            items(games, key = { it.key }) { g ->
                TicketStub(g) { editing = g.key }
                Spacer(Modifier.height(10.dp))
            }
            item("gap$year") { Spacer(Modifier.height(18.dp)) }
        }
    }
    editing?.let { k -> vm.logged(k)?.let { LogSheet(vm, it) { editing = null } } }
}

/** Your record with you watching, in lights. */
internal fun recordBoard(s: LogStats, filter: Int, accent: Int): LedGrid {
    val g = LedGrid(HockeyBoard.COLS, HockeyBoard.ROWS)
    if (s.decided == 0) {
        g.textCenter("GAME LOG", 4, accent)
        g.textCenter("0-0", 15, HockeyBoard.DIM, 2)
        g.textCenter(if (s.games == 0) "ADD YOUR FIRST GAME" else "PICK YOUR SIDE", 34, HockeyBoard.MUTED)
        return g
    }
    g.textCenter(listOf("WITH YOU WATCHING", "WITH YOU THERE", "WITH YOU ON TV")[filter], 4, accent)
    val scale = if (PixelFont.width(s.record, 2) <= HockeyBoard.COLS - 4) 2 else 1
    g.textCenter(s.record, if (scale == 2) 15 else 18, HockeyBoard.WHITE, scale)
    val pct = s.wins * 100 / s.decided
    val (line, color) = when {
        s.streak >= 2 -> "WON ${s.streak} STRAIGHT" to Good.toArgb()
        s.streak <= -2 -> "NO WIN IN ${-s.streak}" to HockeyBoard.WARN
        else -> "WON $pct% OF THEM" to HockeyBoard.MUTED
    }
    g.textCenter(line, 34, color)
    return g
}

@Composable
private fun StatTiles(s: LogStats) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for ((v, l) in listOf("${s.games}" to "GAMES", "${s.goals}" to "GOALS", "${s.rinks.size}" to "RINKS", "${s.overtimes}" to "OT")) {
            CardBox(Modifier.weight(1f)) {
                Column(Modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(v, style = Type.Score, color = TextInk, fontSize = 32.sp, maxLines = 1)
                    Label(l)
                }
            }
        }
    }
}

/** Every NHL rink as a sweater: lit in team colours once you've been to a game there. */
@Composable
private fun RinkStamps(rinks: Set<String>) {
    SectionHead("RINK STAMPS", "${rinks.size} of ${NhlTeams.all.size}")
    CardBox {
        Column(Modifier.padding(horizontal = 8.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            NhlTeams.all.sortedBy { it.abbrev }.chunked(8).forEach { row ->
                Row {
                    row.forEach { t ->
                        val been = t.abbrev in rinks
                        Column(
                            Modifier.weight(1f).clearAndSetSemantics { contentDescription = "${t.fullName} rink, ${if (been) "visited" else "not visited"}" },
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Box(Modifier.alpha(if (been) 1f else 0.3f)) { Crest(if (been) teamColors(t.fullName) else Muted to Card4, 28.dp) }
                            Spacer(Modifier.height(4.dp))
                            Text(t.abbrev, style = Type.Label, color = if (been) TextInk else Dim, letterSpacing = 0.sp, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Highlights(s: LogStats, onOpen: (LoggedGame) -> Unit) {
    val rows = listOfNotNull(s.biggestWin?.let { "Biggest win" to it }, s.wildest?.let { "Most goals" to it })
    SectionHead("HIGHLIGHTS", "")
    CardBox {
        rows.forEachIndexed { i, (label, g) ->
            if (i > 0) PixelRule()
            Row(Modifier.fillMaxWidth().clickable { onOpen(g) }.padding(16.dp, 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(label, style = Type.Title, color = TextInk)
                    Text(FULL_DATE.format(g.start.atZone(ZoneId.systemDefault())), style = Type.Caption, color = Muted)
                }
                Text("${g.away.abbrev} ${g.away.score}–${g.home.score} ${g.home.abbrev}", style = Type.Score, color = TextInk)
            }
        }
    }
    Spacer(Modifier.height(28.dp))
}

/** A logged game as a torn ticket: the home side's colour down the edge, and the result on the stub. */
@Composable
internal fun TicketStub(g: LoggedGame, onClick: () -> Unit) {
    val (c1, c2) = colorsOf(g, g.home)
    val edge = ledColor(c1, c2)
    val stubW = 74.dp
    CardBox(Modifier.clip(CardShape).clickable(onClick = onClick)) {
        Row(
            Modifier.fillMaxWidth().height(IntrinsicSize.Min).drawBehind {
                val u = artPixel()
                drawRect(edge, Offset.Zero, Size(4 * u, size.height))
                // The perforation, and a notch punched out of the card at each end of it.
                val x = size.width - stubW.toPx()
                var y = 6 * u
                while (y < size.height - 6 * u) { drawRect(Line2, Offset(x, y), Size(u, 3 * u)); y += 6 * u }
                for (top in listOf(true, false)) for (r in 0 until 4) {
                    val w = (4 - r) * 2 * u
                    drawRect(Ground, Offset(x + u / 2 - w / 2, if (top) r * u else size.height - (r + 1) * u), Size(w, u))
                }
            },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f).padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 12.dp)) {
                val day = STUB_DATE.format(g.start.atZone(ZoneId.systemDefault())).uppercase()
                val place = if (g.how == How.THERE) g.venue ?: Leagues.byKey(g.league)?.label else Leagues.byKey(g.league)?.label
                Text(
                    listOfNotNull(day, place?.uppercase()).joinToString(" · "), style = Type.Label, letterSpacing = 0.5.sp,
                    color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                StubLine(g, g.away, g.home)
                StubLine(g, g.home, g.away)
                if (g.note.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(g.note, style = Type.Caption, color = Muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            Column(Modifier.width(stubW), horizontalAlignment = Alignment.CenterHorizontally) {
                val r = g.result()
                val word = r?.name ?: if (g.isFinal) "FT" else "SOON"
                Text(
                    word, style = Type.Score, fontSize = if (word.length > 1) 26.sp else 42.sp, textAlign = TextAlign.Center,
                    color = when (r) { Result.W -> Good; Result.OTL, Result.T -> Warn; else -> Muted },
                )
                Label(if (g.how == How.THERE) "THERE" else "TV", color = if (g.how == How.THERE) TextInk else Dim)
            }
        }
    }
}

@Composable
private fun StubLine(g: LoggedGame, s: LogSide, other: LogSide) {
    val losing = g.isFinal && s.score!! < other.score!!
    Row(Modifier.fillMaxWidth().heightIn(min = 32.dp), verticalAlignment = Alignment.CenterVertically) {
        Crest(colorsOf(g, s), 20.dp)
        Spacer(Modifier.width(10.dp))
        Text(
            shortName(g, s), style = Type.Body, fontWeight = FontWeight.Bold, color = if (losing) Muted else TextInk,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
        )
        Text(if (g.isFinal) "${s.score}" else "–", style = Type.Score, fontSize = 28.sp, color = if (losing || !g.isFinal) Dim else TextInk)
    }
}

/** Two buttons on a game: say you're there or watching. Once it's logged, one line to change it. */
@Composable
internal fun LogButtons(vm: BitsportsViewModel, entry: LoggedGame, live: Boolean) {
    val existing = vm.logged(entry.key)
    var editing by remember(entry.key) { mutableStateOf(false) }
    if (existing != null) {
        PixelButton(
            if (existing.how == How.THERE) "In your log: in person" else "In your log: on TV", { editing = true },
            Modifier.fillMaxWidth(), icon = "check", selected = true,
        )
        if (editing) LogSheet(vm, existing) { editing = false }
        return
    }
    val (there, tv) = when {
        entry.isFinal -> "I was there" to "I watched it"
        live -> "I'm here" to "I'm watching"
        else -> "I'm going" to "I'll watch"
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        PixelButton(there, { vm.logGame(entry, How.THERE) }, Modifier.weight(1f), icon = "ticket")
        PixelButton(tv, { vm.logGame(entry, How.TV) }, Modifier.weight(1f), icon = "tv")
    }
}

/** Change how you saw it, who you were pulling for, and a note; or take it out of the log. */
@Composable
private fun LogSheet(vm: BitsportsViewModel, g: LoggedGame, onClose: () -> Unit) {
    PixelSheet(onClose) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).navigationBarsPadding().imePadding()) { LogEditor(vm, g, onClose) }
    }
}

@Composable
internal fun LogEditor(vm: BitsportsViewModel, g: LoggedGame, onClose: () -> Unit) {
    var note by remember(g.key) { mutableStateOf(g.note) }
    Heading("${shortName(g, g.away)} at ${shortName(g, g.home)}".uppercase(), size = 24.sp)
    Text(
        listOfNotNull(FULL_DATE.format(g.start.atZone(ZoneId.systemDefault())), g.venue).joinToString(" · "),
        style = Type.BodySmall, color = Muted,
    )
    Spacer(Modifier.height(20.dp))
    Label("HOW YOU SAW IT")
    Spacer(Modifier.height(8.dp))
    Segmented(listOf("In person", "On TV"), g.how.ordinal) { vm.updateLog(g.copy(how = How.entries[it])) }
    Spacer(Modifier.height(20.dp))
    Label("PULLING FOR")
    Spacer(Modifier.height(8.dp))
    val sides = listOf(g.away.abbrev, g.home.abbrev, null)
    Segmented(listOf(g.away.abbrev, g.home.abbrev, "Nobody"), sides.indexOf(g.rooting).coerceAtLeast(0)) { vm.updateLog(g.copy(rooting = sides[it])) }
    Spacer(Modifier.height(20.dp))
    Label("NOTE")
    Spacer(Modifier.height(8.dp))
    PixelTextField(note, { note = it.take(140); vm.updateLog(g.copy(note = note)) }, "Who you went with, your seats…", Modifier.fillMaxWidth())
    Spacer(Modifier.height(20.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        PixelButton("Remove", { vm.removeLog(g.key); onClose() }, Modifier.weight(1f), textColor = Live)
        PixelButton("Done", onClose, Modifier.weight(1f), PixelButtonKind.Filled)
    }
    Spacer(Modifier.height(20.dp))
}

// ---------- adding past games ----------

/** Tick off games you've been to: an NHL team's season at a time, or a day of any other league. */
@Composable
private fun AddGames(vm: BitsportsViewModel) {
    BackHandler { vm.logAdding = false }
    val zone = ZoneId.systemDefault()
    val leagues = remember(vm.teams, vm.ui.watched) {
        val mine = vm.ui.watched + vm.teams.mapNotNull { Leagues.match(it.sport)?.key }
        Leagues.all.filter { it.key in mine }.ifEmpty { listOf(Leagues.NHL) }
    }
    var leagueKey by rememberSaveable { mutableStateOf(leagues.first().key) }
    val league = Leagues.byKey(leagueKey) ?: Leagues.NHL
    val nhl = league == Leagues.NHL
    var team by rememberSaveable { mutableStateOf(vm.followedAbbrevs().firstOrNull() ?: "EDM") }
    val thisSeason = remember { LocalDate.now(zone).let { if (it.monthValue >= 9) it.year else it.year - 1 } }
    var season by rememberSaveable { mutableIntStateOf(thisSeason) }
    var day by rememberSaveable { mutableStateOf(LocalDate.now(zone).minusDays(1).toString()) }
    var how by rememberSaveable { mutableIntStateOf(0) }
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var tries by remember { mutableIntStateOf(0) }
    val what = if (nhl) "$team $season" else "$leagueKey $day"
    // null while loading; a failure is the feed not answering.
    var found by remember { mutableStateOf<kotlin.Result<List<LoggedGame>>?>(null) }
    LaunchedEffect(what, tries) {
        found = null
        found = if (nhl) vm.pastNhl(team, season) else vm.pastEspn(league, LocalDate.parse(day))
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 6.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.heightIn(min = 52.dp).clickable { vm.logAdding = false }.padding(horizontal = 10.dp), contentAlignment = Alignment.Center) {
                IconLabel("chevron-left", "DONE", color = TextInk)
            }
            Spacer(Modifier.weight(1f))
            Label("${vm.gameLog.size} IN YOUR LOG")
        }
        PixelRule()
        Column(Modifier.padding(horizontal = 16.dp)) {
            Spacer(Modifier.height(14.dp))
            if (leagues.size > 1) {
                ChipRow(leagues.map { it.label }, leagues.indexOf(league)) { leagueKey = leagues[it].key }
                Spacer(Modifier.height(10.dp))
            }
            if (nhl) {
                val order = remember(vm.teams) {
                    val mine = vm.followedAbbrevs()
                    mine.toList() + NhlTeams.all.map { it.abbrev }.sorted().filter { it !in mine }
                }
                ChipRow(order, order.indexOf(team)) { team = order[it] }
                Spacer(Modifier.height(10.dp))
                Stepper(LogMath.seasonLabel(season), "season", canGoOn = season < thisSeason, onBack = { season-- }, onOn = { season++ })
            } else {
                val d = LocalDate.parse(day)
                Stepper(FULL_DATE.format(d), "day", canGoOn = d < LocalDate.now(zone), onBack = { day = d.minusDays(1).toString() }, onOn = { day = d.plusDays(1).toString() })
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PixelButton("Back a month", { day = d.minusMonths(1).toString() }, Modifier.weight(1f), height = 40.dp)
                    PixelButton("Back a year", { day = d.minusYears(1).toString() }, Modifier.weight(1f), height = 40.dp)
                }
            }
            Spacer(Modifier.height(12.dp))
            Segmented(listOf("I was there", "I watched it"), how) { how = it }
            Spacer(Modifier.height(12.dp))
        }
        PixelRule()
        val r = found
        val games = r?.getOrNull()
        when {
            r == null -> LoadingLine("Finding games…")
            games == null -> ErrorLine("Couldn't reach the schedule.") { tries++ }
            games.isEmpty() -> InfoLine(if (nhl) "$team has no finished games in ${LogMath.seasonLabel(season)}." else "No finished ${league.label} games that day.")
            else -> LazyColumn(Modifier.weight(1f)) {
                items(games, key = { it.key }) { g ->
                    val mine = vm.logged(g.key)
                    PastRow(g, team.takeIf { nhl }, mine) {
                        when {
                            mine == null -> vm.logGame(g, How.entries[how], team.takeIf { nhl && it in vm.followedAbbrevs() })
                            // A note is yours, so one stray tap never throws it away.
                            mine.note.isNotBlank() -> editing = g.key
                            else -> vm.removeLog(g.key)
                        }
                    }
                    PixelRule()
                }
            }
        }
    }
    editing?.let { k -> vm.logged(k)?.let { LogSheet(vm, it) { editing = null } } }
}

@Composable
private fun ChipRow(options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEachIndexed { i, o -> PixelButton(o, { onSelect(i) }, selected = i == selected, height = 40.dp, textColor = if (i == selected) TextInk else Muted) }
    }
}

@Composable
private fun Stepper(label: String, unit: String, canGoOn: Boolean, onBack: () -> Unit, onOn: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        StepKey("chevron-left", "Earlier $unit", true, onBack)
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { Heading(label, size = 22.sp) }
        StepKey("chevron-right", "Later $unit", canGoOn, onOn)
    }
}

@Composable
private fun StepKey(icon: String, label: String, enabled: Boolean, onClick: () -> Unit) {
    PixelButtonFrame(onClick, Modifier.width(52.dp).semantics { contentDescription = label }, enabled = enabled) { ink -> PixelIcon(icon, ink, 14.dp) }
}

/** A sunken pixel box with a tick in it once the game is logged. */
@Composable
private fun TickBox(on: Boolean, accent: Color) {
    Box(
        Modifier.size(26.dp).pixelPanel(face = if (on) accent else Ground, border = if (on) accent else Line2, steps = 1),
        contentAlignment = Alignment.Center,
    ) { if (on) PixelIcon("check", accent.ink(), 14.dp) }
}

/** One finished game to tick: from your team's side when browsing a season, both teams otherwise. */
@Composable
internal fun PastRow(g: LoggedGame, team: String?, mine: LoggedGame?, onClick: () -> Unit) {
    val accent = Color(LocalUi.current.accent)
    val home = g.home.abbrev == team
    val opp = if (home) g.away else g.home
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 60.dp).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Crest(colorsOf(g, if (team != null) opp else g.home), 24.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                if (team != null) "${if (home) "vs" else "at"} ${shortName(g, opp)}" else "${g.away.abbrev} at ${g.home.abbrev}",
                style = Type.Title, color = TextInk, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Text(
                listOfNotNull(STUB_DATE.format(g.start.atZone(ZoneId.systemDefault())), g.venue).joinToString(" · "),
                style = Type.Caption, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(10.dp))
        val a = g.away.score; val h = g.home.score
        Text(if (team != null && home) "$h–$a" else "$a–$h", style = Type.Score, color = TextInk)
        val tag = if (g.ending == "REG") "" else g.ending.orEmpty()
        Text(tag, style = Type.Label, color = Muted, modifier = Modifier.width(30.dp).padding(start = 6.dp))
        TickBox(mine != null, accent)
    }
}
