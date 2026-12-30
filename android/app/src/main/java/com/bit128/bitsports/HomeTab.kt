package com.bit128.bitsports

import androidx.compose.foundation.background

import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.runtime.LaunchedEffect

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.bit128.bitsports.alerts.AlertScheduler
import com.bit128.bitsports.nhl.Game
import com.bit128.bitsports.sports.EspnGame
import com.bit128.bitsports.sports.EspnState
import com.bit128.bitsports.ui.HockeyBoard
import com.bit128.bitsports.ui.ArenaBoard
import com.bit128.bitsports.ui.ArenaScene
import com.bit128.bitsports.ui.ArenaView
import com.bit128.bitsports.ui.Art
import com.bit128.bitsports.ui.HouseLights
import com.bit128.bitsports.ui.LedBoard
import com.bit128.bitsports.ui.LedGrid
import com.bit128.bitsports.ui.PixelButton
import com.bit128.bitsports.ui.PixelButtonFrame
import com.bit128.bitsports.ui.PixelButtonKind
import com.bit128.bitsports.ui.PixelFont
import com.bit128.bitsports.ui.PixelIcon
import com.bit128.bitsports.ui.PixelRule

/** Home is only about your teams: their games up top, their news under it. Pull down to refresh. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun HomeTab(vm: BitsportsViewModel) {
    val ui = LocalUi.current
    val nhl = vm.favoriteNhlGames()
    val other = vm.favoriteEspnGames()
    val pull = androidx.compose.material3.pulltorefresh.rememberPullToRefreshState()
    if (pull.isRefreshing) LaunchedEffect(Unit) {
        try { vm.refreshAll() } finally { pull.endRefresh() }
    }
    Box(Modifier.fillMaxSize().nestedScroll(pull.nestedScrollConnection)) {
    HomeColumn(vm, nhl, other, ui)
    // The slapshot: wind up as you pull, fire as it refreshes. Progress is only read inside
    // derived state, so dragging recomposes the strip a stick position at a time, not Home.
    val showStrip by remember { derivedStateOf { pull.isRefreshing || pull.progress > 0f } }
    if (showStrip) {
        val firing = pull.isRefreshing
        val feel = com.bit128.bitsports.ui.rememberFeel()
        LaunchedEffect(firing) { if (firing) feel.crack() }
        val ink = com.bit128.bitsports.ui.TeamInk.of(vm.followedAbbrevs().firstOrNull() ?: "EDM")
        Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).background(Ground)) {
            com.bit128.bitsports.ui.SlapshotStrip({ pull.progress }, firing, ink)
        }
    }
    }
}

@Composable
private fun HomeColumn(vm: BitsportsViewModel, nhl: List<Game>, other: List<EspnGame>, ui: UiPrefs) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        Spacer(Modifier.height(20.dp))
        Jumbotron(vm, nhl, other)
        AlertsOffBanner(vm)
        Spacer(Modifier.height(28.dp))
        YourGames(vm, nhl, other)
        if (vm.followedAbbrevs().any { vm.standingFor(it) != null }) {
            Spacer(Modifier.height(36.dp))
            YourTeamsCards(vm)
        }
        val mine = vm.followedAbbrevs()
        val chase = vm.milestones.filter { it.team in mine }.take(4) + vm.milestones.filter { it.team !in mine && it.big }.take(3)
        com.bit128.bitsports.ui.MilestoneCard(chase, "Your teams first", mine, top = 36.dp)
        if (ui.showNews) {
            Spacer(Modifier.height(36.dp))
            NewsSection(vm)
        }
        Spacer(Modifier.height(40.dp))
        Footer()
    }
}


/**
 * The arena board: your lead game in LED dots. Live beats upcoming beats final. The house
 * lights follow the game (dim before puck drop, bright live, warm after the final), the building
 * under it plays your game out, and on a day with nothing on, the ice gets resurfaced.
 */
@Composable
private fun Jumbotron(vm: BitsportsViewModel, nhl: List<Game>, other: List<EspnGame>) {
    val accent = LocalUi.current.accent.toInt()
    val feel = com.bit128.bitsports.ui.rememberFeel()
    // The board's clock only needs the minute (the last hour counts down on its own ticker), so
    // the view model's 5 s tick doesn't rebuild the board.
    val minuteNow by remember(vm) { derivedStateOf { vm.now.truncatedTo(java.time.temporal.ChronoUnit.MINUTES) } }
    val leadNhl = nhl.firstOrNull()
    val leadOther = other.firstOrNull()
    val useOther = leadOther != null && (leadNhl == null || (leadOther.isLive && !leadNhl.state.isLive))
    val onClick: (() -> Unit)?
    val content: @Composable () -> Unit
    // What's going on in the building under the board: nothing yet, just the ice being cleaned.
    val mine = vm.followedAbbrevs().firstOrNull()
    var scene = ArenaScene.Scene(ArenaScene.Mode.MACHINE, remember(mine, accent) { mine?.let { Art.kitOf(it) } ?: Art.kit(accent, 0xFF22283C.toInt()) }, Art.visitors, HouseLights.DIM)
    when {
        vm.teams.isEmpty() -> {
            content = { LedBoard(messageBoard("PICK YOUR", "TEAMS", "TAP HERE", accent), unlit = Color(HouseLights.DIM.unlit)) }
            onClick = { vm.tab = Tab.SETTINGS }
            scene = scene.copy(mode = ArenaScene.Mode.WARM_UP)
        }
        useOther && leadOther != null -> {
            val g = leadOther
            val has = g.state.hasScore
            fun ints(t: com.bit128.bitsports.sports.EspnTeam) = espnColors(t).let { it.first.toArgb() to it.second.toArgb() }
            val input = HockeyBoard.Input(
                away = g.away.abbrev, awayColors = ints(g.away), home = g.home.abbrev, homeColors = ints(g.home),
                awayScore = g.away.score?.toIntOrNull()?.takeIf { has }, homeScore = g.home.score?.toIntOrNull()?.takeIf { has },
                clock = espnWhen(g).uppercase(), clockColor = if (g.isLive) HockeyBoard.LIVE else HockeyBoard.MUTED,
                awaySub = g.away.record, homeSub = g.home.record, zone = HockeyBoard.Zone.None, progress = null, accent = accent,
            )
            val l = HouseLights.of(g.isLive, g.isOver)
            scene = remember(input, l) { ArenaScene.of(input, l) }
            content = { ArenaBoard(input, l) }
            onClick = { vm.sportsLeague = g.league.key; vm.tab = Tab.SPORTS }
        }
        leadNhl != null -> {
            val g = leadNhl
            val records = vm.standingFor(g.away.abbrev)?.record to vm.standingFor(g.home.abbrev)?.record
            // The last hour before puck drop counts down every second.
            val soon = !g.state.isLive && !g.state.isOver && java.time.Duration.between(minuteNow, g.startUtc).toMinutes() < 61
            val now = com.bit128.bitsports.ui.rememberTicker(1_000, enabled = soon)
            val input = HockeyBoard.input(g, accent, if (soon) now else minuteNow, records)
            // Game day, before puck drop: the board warms up bulb by bulb, once a session.
            val warm = remember(g.id) { !g.state.isLive && !g.state.isOver && vm.warmedUp.add(g.id) }
            val l = HouseLights.of(g.state.isLive, g.state.isOver)
            scene = remember(input, l) { ArenaScene.of(input, l) }
            content = { ArenaBoard(input, l, warmUp = warm) }
            onClick = { vm.openGame(g.id) }
        }
        !vm.gamesLoaded -> {
            content = { LedBoard(messageBoard("LOADING", "", "", accent), unlit = Color(HouseLights.DIM.unlit)) }
            onClick = null
        }
        else -> {
            val next = vm.nextGames.values.minByOrNull { it.startUtc }
            val board = remember(next, accent) {
                if (next != null) {
                    messageBoard("NEXT UP", "${next.away.abbrev} @ ${next.home.abbrev}", whenText(next.startUtc), accent)
                } else {
                    messageBoard("NO GAMES", "TODAY", "", accent)
                }
            }
            // No game today: under the words, the ice gets resurfaced.
            content = { LedBoard(board, unlit = Color(HouseLights.DIM.unlit)) }
            onClick = { vm.tab = Tab.SPORTS }
        }
    }
    val tap = onClick?.let { go -> { feel.tap(); go() } }
    CardBox(if (tap != null) Modifier.clip(CardShape).clickable(onClick = tap) else Modifier) {
        Column(Modifier.padding(10.dp)) {
            content()
            Spacer(Modifier.height(6.dp))
            ArenaView(scene)
        }
    }
}

/** When alerts can't reach you, say so where you'll see it, with the one-tap fix. */
@Composable
private fun AlertsOffBanner(vm: BitsportsViewModel) {
    if (vm.followedAbbrevs().isEmpty()) return
    val ctx = LocalContext.current
    var problem by remember { mutableStateOf(AlertScheduler.problem(ctx)) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME) problem = AlertScheduler.problem(ctx)
        }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs) }
    }
    if (problem == null) return
    Spacer(Modifier.height(16.dp))
    CardBox {
        Column(Modifier.padding(16.dp)) {
            Label("GAME ALERTS ARE BLOCKED", color = Warn)
            Spacer(Modifier.height(8.dp))
            Text(problem!!, style = Type.Body, color = TextInk)
            Spacer(Modifier.height(10.dp))
            PixelButton(
                "Fix it in Alert check", { vm.tab = Tab.SETTINGS },
                kind = PixelButtonKind.Filled, modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** Words on the jumbotron, with a puck and two crossed sticks so it still reads as a rink board. */
fun messageBoard(top: String, mid: String, bottom: String, accent: Int): LedGrid {
    val g = LedGrid(HockeyBoard.COLS, HockeyBoard.ROWS)
    g.textCenter(top, 4, accent)
    if (mid.isNotEmpty()) {
        // Double size only if it clears the players in the corners (they reach 20 columns in).
        val scale = if (PixelFont.width(mid, 2) <= HockeyBoard.COLS - 2 * 24) 2 else 1
        g.textCenter(mid, if (scale == 2) 14 else 17, HockeyBoard.WHITE, scale)
    }
    if (bottom.isNotEmpty()) g.textCenter(bottom.uppercase().take(20), 32, HockeyBoard.MUTED)
    // A skater and a goalie keep the corners, in your colour.
    val kit = com.bit128.bitsports.ui.Art.kit(accent, 0xFF22283C.toInt())
    com.bit128.bitsports.ui.Art.draw(g, "tskate", 0, 0, 0, kit, bottom = 30)
    com.bit128.bitsports.ui.Art.draw(g, "tgoalie", 0, 106, 0, kit, bottom = 30)
    g.sprite(com.bit128.bitsports.ui.Sprites.PUCK, 62, 40, mapOf('k' to HockeyBoard.MUTED))
    return g
}

@Composable
private fun YourGames(vm: BitsportsViewModel, nhl: List<Game>, other: List<EspnGame>) {
    val note = vm.nhlNote()
    SectionHead("YOUR GAMES", note.text.ifEmpty { "Tap a game for the full story" }, noteColor = if (note.warn) Warn else Muted)
    when {
        vm.teams.isEmpty() -> CardBox {
            InfoLine("Pick the teams you care about and this page becomes just them: their games, their news.")
            PixelButtonFrame(
                { vm.tab = Tab.SETTINGS }, kind = PixelButtonKind.Filled, height = 48.dp,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp).fillMaxWidth(),
            ) { ink -> Heading("CHOOSE TEAMS", color = ink) }
        }
        !vm.gamesLoaded && other.isEmpty() -> CardBox { LoadingLine("Loading your games…") }
        else -> {
            val followed = vm.followedAbbrevs()
            nhl.forEachIndexed { i, g ->
                GameCard(g, hero = i == 0, followed = followed, onClick = { vm.openGame(g.id) })
                Spacer(Modifier.height(10.dp))
            }
            other.forEach { g ->
                EspnCard(vm, g) { t -> vm.teams.any { t.matches(it.team) } }
                Spacer(Modifier.height(10.dp))
            }
            if (nhl.isEmpty() && other.isEmpty()) {
                CardBox {
                    if (vm.gamesError != null && vm.games.isEmpty()) {
                        ErrorLine("Your games show here once the NHL feed answers.") { vm.refreshGames() }
                    } else {
                        InfoLine("None of your teams play today.")
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
            NextUp(vm)
            AllGamesLink(vm)
        }
    }
}

/** Followed NHL teams with no game today: when they play next. */
@Composable
private fun NextUp(vm: BitsportsViewModel) {
    val next = vm.nextGames.entries.sortedBy { it.value.startUtc }
    if (next.isEmpty()) return
    CardBox {
        Column(Modifier.padding(vertical = 6.dp)) {
            Row(Modifier.padding(start = 16.dp, top = 10.dp, bottom = 4.dp)) { Label("NEXT UP") }
            next.forEachIndexed { i, (abbrev, g) ->
                if (i > 0) PixelRule(Modifier.padding(horizontal = 16.dp))
                val home = g.home.abbrev == abbrev
                val opp = if (home) g.away.abbrev else g.home.abbrev
                Row(
                    Modifier.fillMaxWidth().clickable { vm.openGame(g.id) }.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Crest(teamName(abbrev), 22.dp)
                    Spacer(Modifier.width(12.dp))
                    Text(
                        "${com.bit128.bitsports.alerts.AlertCopy.nick(abbrev)} ${if (home) "vs" else "at"} ${com.bit128.bitsports.alerts.AlertCopy.nick(opp)}", style = Type.Title,
                        color = TextInk,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                    )
                    Label(whenText(g.startUtc).uppercase())
                }
            }
        }
    }
    Spacer(Modifier.height(10.dp))
}

@Composable
private fun AllGamesLink(vm: BitsportsViewModel) {
    val live = vm.games.count { it.state.isLive } + vm.espnGames.values.flatten().count { it.isLive }
    PixelButtonFrame({ vm.tab = Tab.SPORTS }, Modifier.fillMaxWidth(), height = 48.dp) { ink ->
        Text(
            if (live > 0) "All games · $live live now" else "All of today's games",
            color = ink, style = Type.Body, fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.width(8.dp))
        PixelIcon("chevron-right", ink, 10.dp)
    }
}
