package com.bit128.bitsports

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bit128.bitsports.alerts.AlertNotifier
import com.bit128.bitsports.alerts.AlertScheduler
import com.bit128.bitsports.nhl.NhlTeams
import com.bit128.bitsports.sports.League
import com.bit128.bitsports.sports.Leagues
import com.bit128.bitsports.ui.PixelButton
import com.bit128.bitsports.ui.PixelButtonFrame
import com.bit128.bitsports.ui.PixelButtonKind
import com.bit128.bitsports.ui.PixelIcon
import com.bit128.bitsports.ui.PixelLoading
import com.bit128.bitsports.ui.PixelRule
import com.bit128.bitsports.ui.PixelShape
import com.bit128.bitsports.ui.PixelTextField
import com.bit128.bitsports.ui.pixelPanel
import com.bit128.bitsports.ui.sportIconName

private const val OTHER = "other"

/** Everything you can change lives here: your teams, the sports you watch, and the look. */
@Composable
fun SettingsTab(vm: BitsportsViewModel) {
    val ui = vm.ui
    val ctx = LocalContext.current
    fun set(p: UiPrefs) {
        vm.updateUi(p)
        AlertScheduler.refresh(ctx)
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        Spacer(Modifier.height(20.dp))
        Heading("SETTINGS", size = 26.sp)
        Spacer(Modifier.height(24.dp))

        SectionHead("YOUR TEAMS", "Up to $MAX_PER_SPORT per sport")
        FollowedList(vm)
        Spacer(Modifier.height(14.dp))
        TeamPicker(vm)

        Spacer(Modifier.height(32.dp))
        SectionHead("WATCHED SPORTS", "Shown on the Sports tab")
        CardBox {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                Leagues.all.forEach { l ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        PixelIcon(sportIconName(l.icon), Muted, 16.dp)
                        Spacer(Modifier.width(12.dp))
                        Box(Modifier.weight(1f)) {
                            ToggleRow(l.label, l.key in ui.watched) { on ->
                                vm.updateUi(ui.copy(watched = if (on) ui.watched + l.key else ui.watched - l.key))
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(32.dp))
        SectionHead("LOOK", "")
        CardBox {
            Column(Modifier.padding(horizontal = 16.dp)) {
                Option("Accent", "Buttons, selected tabs and the logo. LIVE stays red; team colours are set below.") {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        ACCENTS.forEach { (name, value) ->
                            val on = ui.accent == value
                            Box(
                                Modifier
                                    .size(40.dp)
                                    .then(if (on) Modifier.pixelPanel(face = Ground, border = TextInk, steps = 2) else Modifier)
                                    .clickable(onClickLabel = name) { vm.updateUi(ui.copy(accent = value)) }
                                    .padding(5.dp)
                                    .pixelPanel(face = Color(value), border = Color(value).darker(0.4f), hi = Color(value).lighter(0.4f), shade = Color(value).darker(0.2f), steps = 1)
                            )
                        }
                    }
                }
                Option("Scores", "Big pixel box scores, or a tight list.") {
                    Segmented(listOf("Big", "Compact"), if (ui.compactScores) 1 else 0) { vm.updateUi(ui.copy(compactScores = it == 1)) }
                }
                Option("Text size", null) {
                    Segmented(listOf("Normal", "Large"), if (ui.largeText) 1 else 0) { vm.updateUi(ui.copy(largeText = it == 1)) }
                }
                Option("Headings", "Sporty pixel headlines like the scoreboard, or plain ones in the reading font.") {
                    Segmented(listOf("Pixel", "Plain"), if (ui.plainHeadings) 1 else 0) { vm.updateUi(ui.copy(plainHeadings = it == 1)) }
                }
                Option("Team colours", "How each team lights up on the boards, heat maps, alerts and widgets. Two teams that look alike in a game are split up for you; pick your own for any team here.") {
                    TeamColorPicker(vm.followedAbbrevs().toList())
                }
                Option("Home page", null, divider = false) {
                    ToggleRow("News under your games", ui.showNews) { vm.updateUi(ui.copy(showNews = it)) }
                    ToggleRow("Blinking LIVE marker", ui.blinkLive) { vm.updateUi(ui.copy(blinkLive = it)); }
                    ToggleRow("Betting odds (game screen + widgets)", ui.showOdds) {
                        vm.updateUi(ui.copy(showOdds = it)); com.bit128.bitsports.widget.Widgets.refresh(ctx)
                    }
                }
            }
        }

        Spacer(Modifier.height(32.dp))
        SectionHead("GOALS + ALERTS", "NHL teams you follow")
        AlertCheck(vm)
        Spacer(Modifier.height(10.dp))
        CardBox {
            Column(Modifier.padding(horizontal = 16.dp)) {
                Option("Goal moment", "What fills the screen when your team scores with the app open. Goal alerts play the animated LED board.") {
                    GoalStylePicker(ui.goalStyle, vm.followedAbbrevs().firstOrNull() ?: "EDM") { vm.updateUi(ui.copy(goalStyle = it)) }
                    Spacer(Modifier.height(4.dp))
                    ToggleRow("8-bit goal horn", ui.goalSound) { vm.updateUi(ui.copy(goalSound = it)) }
                    // Game feel: haptics and 8-bit sound effects (ui/Feel.kt).
                    ToggleRow("Haptics", ui.haptics) { vm.updateUi(ui.copy(haptics = it)) }
                    ToggleRow("8-bit sound effects", ui.soundEffects) { vm.updateUi(ui.copy(soundEffects = it)) }
                    ToggleRow("Puck tink on taps", ui.tapSounds) { vm.updateUi(ui.copy(tapSounds = it)) }
                    PixelButton("Preview", { vm.previewGoal() }, icon = "play", modifier = Modifier.fillMaxWidth())
                }
                Option("Radio", "Listen live on the game screen and the mini scoreboard plays your team's radio call right in GoalPix. Oilers: 880 CHED. Other teams: paste your station's stream link here (it plays in the app) or its listen-live page (opens in the browser); otherwise a TuneIn search.") {
                    var link by remember(ui.radioUrl) { mutableStateOf(ui.radioUrl) }
                    PixelTextField(
                        value = link, onValueChange = { link = it; vm.updateUi(ui.copy(radioUrl = it.trim())) },
                        placeholder = "https://… (optional)",
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Option("Game alerts", "For your NHL teams, even with the app closed.", divider = false) {
                    ToggleRow("30 minutes before puck drop", ui.alertPregame) { set(ui.copy(alertPregame = it)) }
                    ToggleRow("Milestones within reach (game-day morning)", ui.alertMilestones) { set(ui.copy(alertMilestones = it)) }
                    ToggleRow("Goals", ui.alertGoals) { set(ui.copy(alertGoals = it)) }
                    ToggleRow("Goal replays", ui.alertReplays) { set(ui.copy(alertReplays = it)) }
                    ToggleRow("End-of-period stats", ui.alertPeriods) { set(ui.copy(alertPeriods = it)) }
                    ToggleRow("AI period recap (needs bitcall)", ui.alertRecap) { set(ui.copy(alertRecap = it)) }
                    ToggleRow("Final score", ui.alertFinal) { set(ui.copy(alertFinal = it)) }
                    TestAlertButton(vm)
                }
            }
        }

        // Penalties, lead changes, spoiler delay and Live Updates (self-contained, own store).
        Spacer(Modifier.height(10.dp))
        com.bit128.bitsports.ui.AlertControlsSection()

        Spacer(Modifier.height(32.dp))
        SectionHead("ANIMATIONS", "Tap one to play it")
        CardBox {
            Column(Modifier.padding(12.dp)) {
                com.bit128.bitsports.ui.AnimationGallery(vm.followedAbbrevs().firstOrNull() ?: "EDM")
            }
        }

        Spacer(Modifier.height(32.dp))
        SectionHead("BITCAL", "Your NHL games on the calendar")
        BitcalSettings()

        Spacer(Modifier.height(24.dp))
        PixelButton("Reset look and alerts to defaults", { vm.updateUi(UiPrefs()) }, icon = "refresh", height = 48.dp, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(48.dp))
    }
}

@Composable
private fun FollowedList(vm: BitsportsViewModel) {
    CardBox {
        Column(Modifier.padding(16.dp)) {
            if (vm.teams.isEmpty()) {
                Text("No teams yet. Pick a sport below and tap your teams.", style = Type.Body, color = Muted)
                return@Column
            }
            vm.teams.groupBy { it.sport }.entries.forEachIndexed { i, (sport, list) ->
                if (i > 0) Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                    Label(sport.uppercase(), color = TextInk)
                    Spacer(Modifier.weight(1f))
                    Label("${list.size} OF $MAX_PER_SPORT")
                }
                list.forEach { t ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(bottom = 6.dp)
                            .pixelPanel(face = Card2, border = Line, hi = Hi, steps = 2)
                            .heightIn(min = 44.dp)
                            .padding(start = 10.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Crest(t.team, 22.dp)
                        Spacer(Modifier.width(10.dp))
                        Text(t.team, style = Type.Body, color = TextInk, fontWeight = FontWeight.Medium,
                            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        PixelButton("Remove", { vm.removeTeam(t) }, kind = PixelButtonKind.Quiet, icon = "close", height = 40.dp)
                    }
                }
            }
        }
    }
}

/** Pick a league, tap teams to follow them. "Other" keeps the type-any-team-any-sport promise. */
@Composable
private fun TeamPicker(vm: BitsportsViewModel) {
    val accent = Color(LocalUi.current.accent)
    var leagueKey by remember { mutableStateOf(Leagues.NHL.key) }
    val league = Leagues.byKey(leagueKey)
    CardBox {
        Column(Modifier.padding(vertical = 14.dp)) {
            Text("Add teams", style = Type.Title, color = TextInk, modifier = Modifier.padding(horizontal = 16.dp))
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                (Leagues.all.map { it.key to it.label } + (OTHER to "Other")).forEach { (key, label) ->
                    val on = key == leagueKey
                    Box(
                        Modifier
                            .clip(PixelShape(1))
                            .pixelPanel(face = if (on) Card3 else Card2, border = if (on) accent else Card2, hi = if (on) Hi2 else null, steps = 1)
                            .clickable { leagueKey = key }
                            .heightIn(min = 40.dp)
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) { Label(label.uppercase(), color = if (on) TextInk else Muted) }
                }
            }
            Spacer(Modifier.height(12.dp))
            Box(Modifier.padding(horizontal = 16.dp)) {
                if (league == null) FreeformAdd(vm) else LeagueTeams(vm, league)
            }
            if (vm.addMessage.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text(vm.addMessage, style = Type.BodySmall, color = Warn, modifier = Modifier.padding(horizontal = 16.dp))
            }
        }
    }
}

private data class PickTeam(val name: String, val colors: Pair<Color, Color>)

@Composable
private fun LeagueTeams(vm: BitsportsViewModel, league: League) {
    LaunchedEffect(league.key) { vm.loadTeams(league) }
    val options: List<PickTeam>? = if (league == Leagues.NHL) {
        NhlTeams.all.sortedBy { it.fullName }.map { PickTeam(it.fullName, Color(it.colors.first) to Color(it.colors.second)) }
    } else {
        vm.espnTeams[league.key]?.map { PickTeam(it.name, espnColors(it)) }
    }
    if (options == null) {
        PixelLoading("Loading ${league.label} teams…", inset = false)
        return
    }
    val accent = Color(LocalUi.current.accent)
    Column {
        Text("${vm.countFor(league.label)} of $MAX_PER_SPORT picked · tap to follow or unfollow", style = Type.Caption, color = Muted)
        Spacer(Modifier.height(8.dp))
        options.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                pair.forEach { t ->
                    val on = vm.isFollowing(t.name, league.label)
                    Row(
                        Modifier
                            .weight(1f)
                            .clip(PixelShape(2))
                            .pixelPanel(face = if (on) Card3 else Card, border = if (on) accent else Line2, hi = if (on) Hi2 else null, steps = 2)
                            .clickable { vm.toggleTeam(t.name, league.label) }
                            .heightIn(min = 44.dp)
                            .padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Crest(t.colors, 18.dp)
                        Spacer(Modifier.width(8.dp))
                        Text(t.name, style = Type.BodySmall, color = if (on) TextInk else Muted, fontWeight = FontWeight.Medium,
                            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        if (on) PixelIcon("check", accent, 12.dp)
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun FreeformAdd(vm: BitsportsViewModel) {
    var teamInput by remember { mutableStateOf("") }
    var sportInput by remember { mutableStateOf("") }
    Column {
        Text("Any team, any sport. You get its news; scores only for the leagues above.", style = Type.Caption, color = Muted)
        Spacer(Modifier.height(8.dp))
        PixelTextField(
            value = teamInput, onValueChange = { teamInput = it },
            placeholder = "Team",
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            PixelTextField(
                value = sportInput, onValueChange = { sportInput = it },
                placeholder = "Sport or league",
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            PixelButtonFrame(
                {
                    vm.addTeam(teamInput, sportInput)
                    if (vm.addMessage.isEmpty()) { teamInput = ""; sportInput = "" }
                },
                kind = PixelButtonKind.Filled, height = 50.dp,
                modifier = Modifier.weight(1f),
            ) { ink -> Heading("ADD TEAM", color = ink) }
        }
    }
}

/** The four goal moments as live LED previews, two by two; tap one to pick it. */
@Composable
private fun GoalStylePicker(selected: String, team: String, onPick: (String) -> Unit) {
    val accent = Color(LocalUi.current.accent)
    // Several boards at once, so a slower step than the real moment keeps the settings page smooth.
    val frame = com.bit128.bitsports.ui.goalFrame(loop = true, stepMs = 180)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        GOAL_STYLES.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { (label, key) ->
                    val on = key == selected
                    Column(
                        Modifier
                            .weight(1f)
                            .clip(PixelShape(2))
                            .pixelPanel(face = if (on) Card3 else Card2, border = if (on) accent else Line, hi = if (on) Hi2 else Hi, steps = 2)
                            .clickable(onClickLabel = label) { onPick(key) }
                            .padding(8.dp),
                    ) {
                        val grid = remember(key, team, frame) { com.bit128.bitsports.ui.GoalMoments.build(key, team, null, null, frame) }
                        com.bit128.bitsports.ui.LedBoard(grid)
                        Spacer(Modifier.height(6.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Label(label.uppercase(), color = if (on) TextInk else Muted)
                            Spacer(Modifier.weight(1f))
                            if (on) PixelIcon("check", accent, 12.dp)
                        }
                    }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

/** Posts a sample goal alert right now, so you can check alerts reach you before a real game. */
@Composable
private fun TestAlertButton(vm: BitsportsViewModel) {
    val ctx = LocalContext.current
    var note by remember { mutableStateOf<String?>(null) }
    Spacer(Modifier.height(8.dp))
    PixelButton(
        "Send a test alert",
        {
            val sent = AlertNotifier.test(ctx, vm.ui, vm.followedAbbrevs().firstOrNull())
            note = if (sent) "Sent. If nothing showed up, check GoalPix in your phone's notification settings."
            else "Notifications are off for GoalPix. Tap Allow above."
        },
        modifier = Modifier.fillMaxWidth(),
    )
    note?.let {
        Spacer(Modifier.height(6.dp))
        Text(it, style = Type.Caption, color = Muted)
    }
}

@Composable
private fun Option(title: String, note: String?, divider: Boolean = true, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 14.dp)) {
        Text(title, style = Type.Title, color = TextInk)
        if (note != null) {
            Spacer(Modifier.height(4.dp))
            Text(note, style = Type.BodySmall, color = Muted)
        }
        Spacer(Modifier.height(12.dp))
        content()
    }
    if (divider) PixelRule()
}
