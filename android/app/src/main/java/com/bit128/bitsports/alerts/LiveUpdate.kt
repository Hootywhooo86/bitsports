package com.bit128.bitsports.alerts

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import com.bit128.bitsports.R
import com.bit128.bitsports.nhl.Game
import com.bit128.bitsports.nhl.GameDetail
import com.bit128.bitsports.nhl.GoalEvent
import com.bit128.bitsports.nhl.NhlExtrasParser

/**
 * Android 16 Live Updates for a followed game: a promoted ongoing notification with the score,
 * period and clock, and a progress bar with the periods as segments and the goals as points in
 * each team's colour. Android 16 (API 36) draws it with Notification.ProgressStyle and can show
 * it as a status-bar chip and on the lock screen; older Androids get a plain ongoing
 * notification with the same words and an ordinary progress bar.
 *
 * bitsports still compiles against API 34, so the API 36 calls are made by reflection: on
 * phones without them nothing breaks, the notification just isn't promoted.
 */
object LiveUpdate {
    /** API 36 (Android 16) has ProgressStyle and promoted notifications. */
    val supported: Boolean get() = Build.VERSION.SDK_INT >= 36

    /** Android 16 permission (normal, granted at install) and the extra that asks for promotion. */
    const val PERMISSION = "android.permission.POST_PROMOTED_NOTIFICATIONS"
    const val EXTRA_REQUEST_PROMOTED_ONGOING = "android.requestPromotedOngoing"

    /** Unplayed periods and the chip's neutral colour. */
    private const val PERIOD_INK = 0xFF8A8F98.toInt()

    data class Model(
        val title: String,
        val text: String,
        /** A few characters for the status-bar chip. */
        val chip: String,
        val max: Int,
        val progress: Int,
        /** Each period's length in seconds, in order. */
        val segments: List<Int>,
        /** Goals: (game second, scored by the home team). */
        val points: List<Pair<Int, Boolean>>,
    )

    /** Regular-season overtime is five minutes; playoff overtime is a full period. */
    fun periodLength(gameId: Long, period: Int): Int =
        if (period <= 3) 1200 else if (gameId.toString().let { it.length >= 6 && it.substring(4, 6) == "03" }) 1200 else 300

    fun model(d: GameDetail, goals: List<GoalEvent>): Model {
        val g = d.game
        val c = g.clock
        val shootout = c?.periodType == "SO" || d.plays.any { it.periodType == "SO" }
        // Regulation, plus each overtime that's been reached (a shootout follows one overtime).
        val reached = listOfNotNull(c?.takeIf { it.periodType != "SO" }?.period) +
            goals.filter { it.periodType != "SO" }.map { it.period } + (if (shootout) listOf(4) else emptyList())
        val lastPeriod = maxOf(3, reached.maxOrNull() ?: 0)
        val segments = (1..lastPeriod).map { periodLength(g.id, it) }
        fun before(p: Int) = segments.take((p - 1).coerceAtLeast(0)).sum()
        val max = segments.sum()
        val progress = when {
            g.state.isOver || shootout -> max
            c == null || !g.state.isLive -> 0
            c.inIntermission -> before(c.period + 1)
            else -> {
                val left = NhlExtrasParser.seconds(c.timeRemaining) ?: 0
                before(c.period) + (periodLength(g.id, c.period) - left).coerceIn(0, periodLength(g.id, c.period))
            }
        }.coerceIn(0, max)
        val points = goals.filter { it.periodType != "SO" && it.period <= lastPeriod }.map { goal ->
            val sec = (before(goal.period) + (NhlExtrasParser.seconds(goal.timeInPeriod) ?: 0)).coerceIn(0, max)
            sec to (goal.teamAbbrev == g.home.abbrev)
        }
        val sog = if (g.away.sog != null && g.home.sog != null) " · SOG ${g.away.sog}–${g.home.sog}" else ""
        return Model(
            title = "${g.away.abbrev} ${g.away.score ?: 0}–${g.home.score ?: 0} ${g.home.abbrev}",
            text = (AlertCopy.scoreboardLine(g).ifBlank { "Starting soon" }) + sog,
            chip = "${g.away.score ?: 0}–${g.home.score ?: 0}",
            max = max, progress = progress, segments = segments, points = points,
        )
    }

    /** True when Android lets bitsports' notifications be promoted (always false before Android 16). */
    fun canPromote(context: Context): Boolean = supported && runCatching {
        NotificationManager::class.java.getMethod("canPostPromotedNotifications")
            .invoke(context.getSystemService(NotificationManager::class.java)) as Boolean
    }.getOrDefault(false)

    /** Android 16's page where you allow Live Updates for bitsports. */
    fun settingsIntent(context: Context): Intent =
        Intent("android.settings.APP_NOTIFICATION_PROMOTION_SETTINGS")
            .putExtra("android.provider.extra.APP_PACKAGE", context.packageName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun build(context: Context, d: GameDetail, goals: List<GoalEvent>, stale: String?, stopIntent: PendingIntent): Notification {
        val m = model(d, goals)
        val g = d.game
        val (awayInk, homeInk) = com.bit128.bitsports.ui.TeamInk.pair(g.away.abbrev, g.home.abbrev)
        val b = Notification.Builder(context, AlertNotifier.CH_LIVE)
            .setSmallIcon(R.drawable.ic_stat_puck)
            .setContentTitle(m.title)
            .setContentText(if (stale != null) "${m.text} · $stale" else m.text)
            .setOngoing(!g.state.isOver)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_PROGRESS)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setContentIntent(AlertNotifier.openGameIntent(context, g.id))
            .addAction(Notification.Action.Builder(null, "Open game", AlertNotifier.openGameIntent(context, g.id)).build())
        listenIntent(context, g)?.let { b.addAction(Notification.Action.Builder(null, "Listen live", it).build()) }
        b.addAction(Notification.Action.Builder(null, "Stop for tonight", stopIntent).build())

        val style = if (supported) progressStyle(context, m, awayInk, homeInk) else null
        if (style != null) {
            b.setStyle(style)
            call(b, "setShortCriticalText", String::class.java, m.chip)
            // Android 16.1 has a builder call for this; 16.0 reads the extra.
            call(b, "setRequestPromotedOngoing", Boolean::class.javaPrimitiveType!!, true)
            b.addExtras(android.os.Bundle().apply { putBoolean(EXTRA_REQUEST_PROMOTED_ONGOING, true) })
        } else {
            b.setProgress(m.max, m.progress, false)
            if (supported) b.addExtras(android.os.Bundle().apply { putBoolean(EXTRA_REQUEST_PROMOTED_ONGOING, true) })
        }
        return b.build()
    }

    private fun call(target: Any, name: String, type: Class<*>, value: Any) {
        runCatching { target.javaClass.getMethod(name, type).invoke(target, value) }
    }

    /** Notification.ProgressStyle with the periods as segments and the goals as points, or null if unavailable. */
    private fun progressStyle(context: Context, m: Model, awayInk: Int, homeInk: Int): Notification.Style? = runCatching {
        val int = Int::class.javaPrimitiveType!!
        val styleClass = Class.forName("android.app.Notification\$ProgressStyle")
        val segmentClass = Class.forName("android.app.Notification\$ProgressStyle\$Segment")
        val pointClass = Class.forName("android.app.Notification\$ProgressStyle\$Point")
        val style = styleClass.getConstructor().newInstance()
        val segments = m.segments.map { len ->
            segmentClass.getConstructor(int).newInstance(len).also { segmentClass.getMethod("setColor", int).invoke(it, PERIOD_INK) }
        }
        val points = m.points.map { (sec, home) ->
            pointClass.getConstructor(int).newInstance(sec).also { pointClass.getMethod("setColor", int).invoke(it, if (home) homeInk else awayInk) }
        }
        styleClass.getMethod("setProgressSegments", List::class.java).invoke(style, segments)
        styleClass.getMethod("setProgressPoints", List::class.java).invoke(style, points)
        styleClass.getMethod("setProgress", int).invoke(style, m.progress)
        styleClass.getMethod("setStyledByProgress", Boolean::class.javaPrimitiveType).invoke(style, true)
        styleClass.getMethod("setProgressTrackerIcon", Icon::class.java).invoke(style, Icon.createWithResource(context, R.drawable.ic_stat_puck))
        style as Notification.Style
    }.getOrNull()

    /** Your team's radio, one tap from the Live Update, while the game is on. */
    private fun listenIntent(context: Context, g: Game): PendingIntent? {
        if (g.state.isOver) return null
        val mine = AlertScheduler.followedAbbrevs(context).firstOrNull { it == g.away.abbrev || it == g.home.abbrev } ?: return null
        val station = com.bit128.bitsports.nhl.NhlRadio.forTeam(mine, com.bit128.bitsports.PrefsStore(context).load().radioUrl)
        val request = ("radio" + g.id).hashCode()
        return station.stream?.let { com.bit128.bitsports.radio.RadioService.playPending(context, station.name, it, mine, request) }
            ?: PendingIntent.getActivity(context, request, Intent(Intent.ACTION_VIEW, Uri.parse(station.url)),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }
}
