package com.bit128.bitsports.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.bit128.bitsports.nhl.GoalEvent

/**
 * The full-screen GOAL moment: an LED board in the style you picked, or a special one for a hat
 * trick, power-play or empty-net goal, or a career milestone. About 3.2s, tap to dismiss.
 */
@Composable
fun GoalMoment(goal: GoalEvent, style: String, sound: Boolean, special: GoalSpecial? = null, scoredHome: Boolean = false, onDone: () -> Unit) {
    // Reduced motion: hold one finished frame instead of animating.
    val still = rememberReducedMotion()
    val feel = rememberFeel()
    // The horn (preloaded in a SoundPool, so it fires on the first frame) and the
    // long-short-short-long buzz, together with the board. Tapping it away stops the horn.
    DisposableEffect(goal.gameId, goal.eventId) {
        val horn = feel.goal(sound)
        onDispose { Sfx.stop(horn) }
    }
    LaunchedEffect(goal.gameId, goal.eventId) {
        pixelWait(3_200)
        onDone()
    }
    val frame = goalFrame(running = !still)
    val preview = goal.gameId < 0
    // The shockwave blows up the score from before this goal and rebuilds the new one.
    val after = "${goal.awayScore}-${goal.homeScore}"
    val before = if (scoredHome) "${goal.awayScore}-${goal.homeScore - 1}" else "${(goal.awayScore - 1).coerceAtLeast(0)}-${goal.homeScore}"
    val grid = remember(style, goal, frame, special) {
        GoalMoments.build(style, goal.teamAbbrev, if (preview) null else goal.scorer, if (preview) null else goal.scorerTotal,
            if (still) 24 else frame, special, before, after)
    }
    Box(
        Modifier.fillMaxSize().background(Color.Black).clickable(onClick = onDone).padding(16.dp),
        contentAlignment = Alignment.Center,
    ) {
        LedBoard(grid)
    }
}

/**
 * A frame counter at [stepMs] a step while [running], on the shared frame clock; [loop] restarts
 * it after a short hold.
 */
@Composable
fun goalFrame(running: Boolean = true, loop: Boolean = false, stepMs: Long = PixelClock.STEP): Int {
    val frame = rememberPixelFrame(stepMs, running)
    return if (loop) frame % (GoalMoments.FRAMES + 6) else frame
}
