package com.bit128.bitsports.alerts

import android.content.Context
import android.os.Build

/**
 * The finer alert choices: penalty and lead-change alerts, a spoiler delay for a broadcast that
 * runs behind the live feed, and Android 16 Live Updates. Kept in their own preferences file so
 * they sit beside the look-and-alerts prefs without changing them.
 */
data class AlertControls(
    val penalties: Boolean = false,
    val leadChanges: Boolean = false,
    /** Seconds every alert (and the live scoreboard) is held back; one of [SPOILER_DELAYS]. */
    val spoilerDelaySec: Int = 0,
    /** Live Update for followed games, unless a game screen says otherwise. On by default where Android shows them. */
    val liveUpdates: Boolean = LiveUpdate.supported,
) {
    companion object {
        val SPOILER_DELAYS = listOf(0, 15, 30, 45, 60, 90)
    }
}

/** Adds the finer choices to the base alert switches. */
fun AlertPrefs.with(c: AlertControls) = copy(penalties = c.penalties, leadChanges = c.leadChanges)

class AlertControlsStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("bitsports.alertcontrols", Context.MODE_PRIVATE)

    fun load(): AlertControls {
        val d = AlertControls()
        return AlertControls(
            penalties = prefs.getBoolean("penalties", d.penalties),
            leadChanges = prefs.getBoolean("leadChanges", d.leadChanges),
            spoilerDelaySec = prefs.getInt("spoilerDelaySec", d.spoilerDelaySec).takeIf { it in AlertControls.SPOILER_DELAYS } ?: 0,
            liveUpdates = prefs.getBoolean("liveUpdates", d.liveUpdates),
        )
    }

    fun save(c: AlertControls) {
        prefs.edit()
            .putBoolean("penalties", c.penalties)
            .putBoolean("leadChanges", c.leadChanges)
            .putInt("spoilerDelaySec", c.spoilerDelaySec)
            .putBoolean("liveUpdates", c.liveUpdates)
            .apply()
    }

    /** This game's Live Update: its own switch from the game screen, else the Settings default. */
    fun liveUpdateFor(gameId: Long): Boolean =
        if (prefs.contains("live.$gameId")) prefs.getBoolean("live.$gameId", false) else load().liveUpdates

    fun setLiveUpdate(gameId: Long, on: Boolean) {
        // Only a handful of games are ever switched; drop the oldest so the file can't grow forever.
        val old = prefs.all.keys.filter { it.startsWith("live.") }.sorted().dropLast(40)
        prefs.edit().apply { old.forEach { remove(it) } }.putBoolean("live.$gameId", on).apply()
    }
}

/**
 * Holds each poll back [delayMs] before it's acted on, so alerts and the scoreboard land with a
 * delayed broadcast instead of ahead of it. Only the newest due poll matters: AlertPlanner works
 * out everything that happened since the last one it saw.
 */
class SpoilerBuffer<T>(private val delayMs: Long) {
    private val queue = ArrayDeque<Pair<Long, T>>()

    fun push(atMs: Long, item: T) {
        if (delayMs <= 0) queue.clear()
        queue.addLast(atMs to item)
    }

    /** The newest item at least [delayMs] old (older ones are dropped), or null if none is due yet. */
    fun takeDue(nowMs: Long): T? {
        var due: T? = null
        while (queue.isNotEmpty() && nowMs - queue.first().first >= delayMs) due = queue.removeFirst().second
        return due
    }

    /** Milliseconds until the next held item is due, or null when nothing is held. */
    fun nextDueInMs(nowMs: Long): Long? = queue.firstOrNull()?.let { (it.first + delayMs - nowMs).coerceAtLeast(0) }

    val isEmpty get() = queue.isEmpty()
}
