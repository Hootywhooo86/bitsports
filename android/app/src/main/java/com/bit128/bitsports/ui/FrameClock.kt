package com.bit128.bitsports.ui

import android.content.Context
import android.provider.Settings
import androidx.compose.animation.core.Easing
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalContext
import kotlin.math.floor

/**
 * One animation clock for every LED board. Frames advance on the display's own frame callbacks
 * (withFrameNanos) rather than delay(), so boards stay in step with each other and with the
 * screen, pause when the app is off screen, and never drift.
 *
 * Rates are shared: everything is a multiple of a 60 ms half-step.
 */
object PixelClock {
    /** The standard board step: scoreboards, goal moments, the final horn, the gallery. */
    const val STEP = 120L
    /** Quick moves: the slapshot, the bulbs warming up, rank arrows, the odds swing. */
    const val FAST = 60L
    /** Slow, ambient things: the crowd, idle loops. */
    const val SLOW = 240L

    /** Pure: how many [periodMs] frames have passed after [elapsedNanos]. */
    fun frameAt(elapsedNanos: Long, periodMs: Long): Int =
        (elapsedNanos.coerceAtLeast(0) / (periodMs.coerceAtLeast(1) * 1_000_000L)).toInt()

    /** An easing that moves in [steps] hard steps, like a sprite on an 8-bit console. */
    fun stepped(steps: Int): Easing = Easing { x -> if (x >= 1f) 1f else floor(x * steps) / steps }
}

/**
 * A frame counter that ticks every [periodMs] while [running]. [keys] restart it from 0.
 * With [limit], it stops at that frame (for one-shot animations).
 */
@Composable
fun rememberPixelFrame(periodMs: Long = PixelClock.STEP, running: Boolean = true, limit: Int = Int.MAX_VALUE, vararg keys: Any?): Int {
    var frame by remember(*keys) { mutableIntStateOf(0) }
    if (running && frame < limit) LaunchedEffect(periodMs, limit, *keys) {
        // Carry on from where we were (pausing keeps the frame), not from 0.
        val already = frame
        val start = withFrameNanos { it }
        while (frame < limit) {
            val f = withFrameNanos { now -> already + PixelClock.frameAt(now - start, periodMs) }.coerceAtMost(limit)
            if (f != frame) frame = f
        }
    }
    return frame
}

/**
 * Suspends through [count] frames of [periodMs] on the frame clock, calling [onFrame] with each
 * new frame (1..count). For effects that step a value along and then do something else.
 */
suspend fun pixelSteps(count: Int, periodMs: Long = PixelClock.STEP, onFrame: (Int) -> Unit) {
    if (count <= 0) return
    val start = withFrameNanos { it }
    var last = 0
    while (last < count) {
        val f = withFrameNanos { now -> PixelClock.frameAt(now - start, periodMs) }.coerceAtMost(count)
        if (f != last) { last = f; onFrame(f) }
    }
}

/** Suspends for [ms] on the frame clock. */
suspend fun pixelWait(ms: Long) = pixelSteps(1, ms) {}

/** Reduced motion: Android's "Remove animations" (animator duration scale 0). */
fun reducedMotion(context: Context): Boolean =
    runCatching { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }.getOrDefault(false)

@Composable
fun rememberReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember { reducedMotion(context) }
}
