package com.bit128.bitsports.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bit128.bitsports.*
import com.bit128.bitsports.alerts.AlertControls
import com.bit128.bitsports.alerts.AlertControlsStore
import com.bit128.bitsports.alerts.LiveUpdate
import com.bit128.bitsports.nhl.Game

/**
 * Settings → Goals + alerts: penalty and lead-change alerts, the spoiler delay, and Live Updates.
 * Self-contained: it reads and saves its own store.
 */
@Composable
fun AlertControlsSection() {
    val ctx = LocalContext.current
    val store = remember { AlertControlsStore(ctx) }
    var c by remember { mutableStateOf(store.load()) }
    fun set(n: AlertControls) { c = n; store.save(n) }
    CardBox {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Text("More alerts", color = TextInk, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(4.dp))
            Text("Goals, period ends and finals are switched above. Lead changes are for when you'd rather not hear every goal.", color = Muted, fontSize = 13.sp)
            ToggleRow("Penalties", c.penalties) { set(c.copy(penalties = it)) }
            ToggleRow("Lead changes (when Goals is off)", c.leadChanges) { set(c.copy(leadChanges = it)) }
            HorizontalDivider(color = Line, modifier = Modifier.padding(vertical = 10.dp))

            Text("Spoiler delay", color = TextInk, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(4.dp))
            Text("Watching on TV or a stream that runs behind? Alerts and the live scoreboard wait this long, so they don't beat the play. Takes effect from the next game you follow.",
                color = Muted, fontSize = 13.sp)
            Spacer(Modifier.height(10.dp))
            val delays = AlertControls.SPOILER_DELAYS
            Segmented(delays.map { if (it == 0) "Off" else "${it}s" }, delays.indexOf(c.spoilerDelaySec).coerceAtLeast(0)) {
                set(c.copy(spoilerDelaySec = delays[it]))
            }
            HorizontalDivider(color = Line, modifier = Modifier.padding(vertical = 10.dp))

            Text("Live Updates", color = TextInk, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(4.dp))
            Text(
                if (LiveUpdate.supported) "While your team plays: score, period and clock in the status bar and on the lock screen, with a progress bar of the periods and every goal. Each game screen can switch it for that game."
                else "Live Updates need Android 16. Here it's an ongoing notification with the score, clock and a period progress bar, in place of the LED mini scoreboard.",
                color = Muted, fontSize = 13.sp,
            )
            ToggleRow("Live Update for your games", c.liveUpdates) { set(c.copy(liveUpdates = it)) }
            if (LiveUpdate.supported && c.liveUpdates && !LiveUpdate.canPromote(ctx)) {
                Spacer(Modifier.height(6.dp))
                OutlinedButton(
                    onClick = { runCatching { ctx.startActivity(LiveUpdate.settingsIntent(ctx)) } },
                    border = BorderStroke(1.dp, Line2), shape = RoundedCornerShape(11.dp),
                    modifier = Modifier.fillMaxWidth().height(44.dp),
                ) { Text("Allow Live Updates for bitsports", color = TextInk, fontWeight = FontWeight.SemiBold) }
            }
        }
    }
}

/** On a followed game's screen: this game's Live Update, on or off. */
@Composable
fun LiveUpdateToggle(g: Game, followed: Set<String>) {
    if (g.state.isOver || !g.scheduleOk || (g.away.abbrev !in followed && g.home.abbrev !in followed)) return
    val ctx = LocalContext.current
    val store = remember { AlertControlsStore(ctx) }
    var on by remember(g.id) { mutableStateOf(store.liveUpdateFor(g.id)) }
    ToggleRow(if (LiveUpdate.supported) "Live Update in the status bar" else "Live Update notification", on) {
        on = it
        store.setLiveUpdate(g.id, it)
    }
}
