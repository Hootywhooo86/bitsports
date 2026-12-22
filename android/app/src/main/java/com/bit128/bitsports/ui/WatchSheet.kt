package com.bit128.bitsports.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bit128.bitsports.*
import com.bit128.bitsports.alerts.GameWatchService
import com.bit128.bitsports.nhl.Game
import com.bit128.bitsports.nhl.GameAnalysis
import com.bit128.bitsports.nhl.GameDetail
import com.bit128.bitsports.nhl.GameExtras
import com.bit128.bitsports.nhl.NhlRadio
import com.bit128.bitsports.nhl.WatchOptions
import com.bit128.bitsports.overlay.OverlayService
import com.bit128.bitsports.radio.RadioService

/**
 * The media bar under the board: one row of pixel keys for everything you can do with the game.
 * WATCH opens every legal way to follow it; LISTEN plays (or opens) each side's radio call;
 * CLIPS runs every goal back to back. Under it, the alerts watcher for a game still to come.
 */
@Composable
fun MediaBar(vm: BitsportsViewModel, g: Game, d: GameDetail?, x: GameExtras?) {
    val ctx = LocalContext.current
    val followed = vm.followedAbbrevs()
    var open by remember { mutableStateOf(false) }
    val mine = listOf(g.away.abbrev, g.home.abbrev).firstOrNull { it in followed } ?: g.home.abbrev
    val goals = d?.let { GameAnalysis.goals(it) }.orEmpty()
    val firstClip = goals.firstOrNull { it.clipUrl != null }
    val options = remember(x?.broadcasts, g.state, goals.size) {
        WatchOptions.of(g, x?.broadcasts.orEmpty(), NhlRadio.forTeam(mine, vm.ui.radioUrl), firstClip != null)
    }
    val radio by RadioService.state.collectAsState()
    // Listen live: your team's station first (or the station you set in Settings), else both
    // teams'. Stations with a stream (880 CHED) play right here, with the screen off too; the
    // rest open the broadcaster's own page.
    val ours = listOf(g.away.abbrev, g.home.abbrev).filter { it in followed }
    val listenTeams = if (g.state.isOver) emptyList() else ours.ifEmpty { listOf(g.away.abbrev, g.home.abbrev) }
    val accent = Color(LocalUi.current.accent)

    Spacer(Modifier.height(10.dp))
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        val free = options.count { it.free }
        MediaKey(
            "play", "WATCH", "${options.size} ways" + if (free > 0) " · $free free" else "",
            onClick = { open = true }, kind = PixelButtonKind.Filled, modifier = Modifier.weight(1.15f),
        )
        listenTeams.forEach { abbrev ->
            val custom = vm.ui.radioUrl
            val station = NhlRadio.forTeam(abbrev, if (abbrev in ours) custom else null)
            val stream = station.stream
            val on = stream != null && radio.url == stream && radio.status != RadioService.Status.IDLE
            val sounding = on && (radio.status == RadioService.Status.PLAYING || radio.status == RadioService.Status.CONNECTING)
            val (icon, title) = when {
                !on -> "radio" to "LISTEN"
                radio.status == RadioService.Status.CONNECTING -> "radio" to "TUNING"
                radio.status == RadioService.Status.FAILED -> "refresh" to "RETRY"
                radio.status == RadioService.Status.PAUSED -> "play" to "PLAY"
                else -> "stop" to "STOP"
            }
            val name = if (station.official) station.name else if (abbrev in ours && custom.isNotBlank()) "Your station" else "Find the call"
            val live = on && radio.status == RadioService.Status.PLAYING
            MediaKey(
                icon, title, if (live) "$abbrev · LIVE" else if (listenTeams.size > 1) abbrev else "$abbrev · $name",
                onClick = {
                    when {
                        stream == null -> ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(station.url)))
                        sounding -> RadioService.stop(ctx)
                        else -> RadioService.play(ctx, station.name, stream, abbrev)
                    }
                },
                selected = on, subColor = if (on) accent else null, modifier = Modifier.weight(1f),
            )
        }
        if (firstClip != null) {
            MediaKey(
                "play", "CLIPS", "${goals.count { it.clipUrl != null }} goal${if (goals.count { it.clipUrl != null } == 1) "" else "s"}",
                onClick = { vm.playClips(g, goals, firstClip) }, modifier = Modifier.weight(1f),
            )
        }
    }
    AlertsWatcher(g, followed)
    if (open) WatchSheet(vm, g, goals, options, mine) { open = false }
}

/** One key of the media bar: an icon and a word, with a line under it. */
@Composable
private fun MediaKey(
    icon: String, title: String, sub: String, onClick: () -> Unit, modifier: Modifier = Modifier,
    kind: PixelButtonKind = PixelButtonKind.Outline, selected: Boolean = false, subColor: Color? = null,
    height: Dp = 58.dp,
) {
    PixelButtonFrame(onClick, modifier.fillMaxHeight(), kind, selected = selected, height = height, contentPadding = PaddingValues(horizontal = 4.dp)) { ink ->
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PixelIcon(icon, ink, 11.dp)
                Spacer(Modifier.width(5.dp))
                Text(title, color = ink, style = Type.Label, letterSpacing = 0.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
            }
            Spacer(Modifier.height(3.dp))
            Text(
                sub, color = subColor ?: if (kind == PixelButtonKind.Filled) ink else Muted, style = Type.Caption,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Starts the background watcher (mini scoreboard + alerts) for a game that isn't over. */
@Composable
private fun AlertsWatcher(g: Game, followed: Set<String>) {
    if (g.state.isOver || !g.scheduleOk) return
    val ctx = LocalContext.current
    var started by remember(g.id) { mutableStateOf(false) }
    val yours = g.away.abbrev in followed || g.home.abbrev in followed
    Spacer(Modifier.height(6.dp))
    PixelButton(
        when {
            started -> "Watching · mini scoreboard is in your notifications"
            yours -> "Watch now · auto-starts 15 min before puck drop"
            else -> "Watch this game with alerts"
        },
        onClick = { started = GameWatchService.start(ctx, g.id) },
        enabled = !started, icon = if (started) "check" else "alert", height = 40.dp,
        modifier = Modifier.fillMaxWidth(),
    )
}

/**
 * WATCH: every legal way to follow this game right now, free ones first (CBC Gem when it's
 * Hockey Night in Canada, the radio call, the goal clips, NHL GameCenter), then the services
 * carrying it. Pick one and, if you like, the bitsports scoreboard floats over it.
 */
@Composable
private fun WatchSheet(
    vm: BitsportsViewModel, g: Game, goals: List<com.bit128.bitsports.nhl.GoalEvent>,
    options: List<WatchOptions.Option>, mine: String, onClose: () -> Unit,
) {
    val ctx = LocalContext.current
    var float by remember { mutableStateOf(OverlayService.allowed(ctx)) }
    PixelSheet(onDismiss = onClose) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 28.dp)) {
            Heading("WATCH ${g.away.abbrev} @ ${g.home.abbrev}", size = 24.sp)
            Spacer(Modifier.height(4.dp))
            Text("Free first. Services need their own account.", color = Muted, style = Type.BodySmall)
            Spacer(Modifier.height(12.dp))
            // The floating scoreboard rides on top of whatever you pick.
            ToggleRow("Float the bitsports scoreboard over it", float) { on ->
                if (on && !OverlayService.allowed(ctx)) ctx.startActivity(OverlayService.permissionIntent(ctx))
                float = on
            }
            if (float && !OverlayService.allowed(ctx)) {
                Text("Allow bitsports to display over other apps, then come back.", color = Warn, style = Type.Caption)
            }
            Spacer(Modifier.height(8.dp))
            PixelRule()
            options.forEach { o ->
                val usable = o.url != null || o.kind == WatchOptions.Kind.CLIPS
                Row(
                    Modifier.fillMaxWidth().clip(PixelShape(1))
                        .clickable(enabled = usable) {
                            onClose()
                            when (o.kind) {
                                WatchOptions.Kind.RADIO -> RadioService.play(ctx, o.name.removeSuffix(" radio"), o.url!!, mine)
                                WatchOptions.Kind.CLIPS -> goals.firstOrNull { it.clipUrl != null }?.let { vm.playClips(g, goals, it) }
                                else -> {
                                    if (float && !g.state.isOver) OverlayService.start(ctx, g.id)
                                    try {
                                        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(o.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                    } catch (e: android.content.ActivityNotFoundException) {
                                        // A bit128:// link with 128bitPlay not installed.
                                        android.widget.Toast.makeText(ctx, "Install ${o.name} to watch this way", android.widget.Toast.LENGTH_SHORT).show()
                                    }
                                }
                            }
                        }
                        .padding(vertical = 12.dp, horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(o.name, color = if (usable) TextInk else Muted, style = Type.Title, fontSize = Type.Body.fontSize)
                            if (o.free) {
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    "FREE", color = Color.Black, style = Type.Label, fontWeight = FontWeight.Bold,
                                    modifier = Modifier.clip(PixelShape(1)).background(Free).padding(horizontal = 5.dp, vertical = 1.dp),
                                )
                            }
                        }
                        Text(o.detail, color = Muted, style = Type.Caption)
                    }
                    Spacer(Modifier.width(10.dp))
                    PixelIcon(
                        when (o.kind) {
                            WatchOptions.Kind.RADIO -> "radio"
                            WatchOptions.Kind.CLIPS -> "play"
                            WatchOptions.Kind.TV -> "tv"
                            else -> "out"
                        },
                        if (usable) TextInk else Muted, 14.dp,
                    )
                }
                PixelRule()
            }
            if (!g.state.isOver) {
                Spacer(Modifier.height(14.dp))
                PixelButton(
                    "Just float the scoreboard",
                    {
                        onClose()
                        if (!OverlayService.start(ctx, g.id)) ctx.startActivity(OverlayService.permissionIntent(ctx))
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("Drag it anywhere. Tap to resize, double-tap to close.", color = Dim, style = Type.Caption, modifier = Modifier.padding(top = 6.dp))
            }
        }
    }
}
