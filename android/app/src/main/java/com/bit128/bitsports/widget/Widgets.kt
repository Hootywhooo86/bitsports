package com.bit128.bitsports.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import com.bit128.bitsports.MainActivity
import com.bit128.bitsports.PrefsStore
import com.bit128.bitsports.R
import com.bit128.bitsports.alerts.AlertCopy
import com.bit128.bitsports.alerts.AlertNotifier
import com.bit128.bitsports.alerts.AlertPlanner
import com.bit128.bitsports.alerts.AlertScheduler
import com.bit128.bitsports.nhl.DirectNhlSource
import com.bit128.bitsports.nhl.Game
import com.bit128.bitsports.nhl.GameAnalysis
import com.bit128.bitsports.nhl.GameDetail
import com.bit128.bitsports.nhl.GameOdds
import com.bit128.bitsports.nhl.NhlOddsParser
import com.bit128.bitsports.nhl.NhlRadio
import com.bit128.bitsports.nhl.OddsHistory
import com.bit128.bitsports.ui.OddsMeter
import com.bit128.bitsports.nhl.NhlTeams
import com.bit128.bitsports.nhl.Strengths
import com.bit128.bitsports.radio.RadioService
import com.bit128.bitsports.ui.HeatMap
import com.bit128.bitsports.ui.HockeyBoard
import com.bit128.bitsports.ui.ScoreFormat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Team score: your team's game today, two big numbers. */
class TeamWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = Widgets.refresh(context, goAsync())
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) =
        Widgets.refresh(context, goAsync())
    override fun onDeleted(context: Context, ids: IntArray) = ids.forEach { WidgetPrefs(context).delete(it) }
}

/** Score + heat map: the score over an LED rink of where each team is shooting from. */
class RinkWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = Widgets.refresh(context, goAsync())
    // Resized: redraw to the new shape straight away, not at the next tick.
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) = Widgets.redraw(context)
    override fun onDeleted(context: Context, ids: IntArray) = ids.forEach { WidgetPrefs(context).delete(it) }
}

/** NHL tonight: every game on one LED arena board, followed teams underlined. */
/** Your fantasy lists, live: one LED board per list, flipping. */
class FantasyWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = Widgets.refresh(context)
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) = Widgets.redraw(context)
}

class ScoresWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = Widgets.refresh(context, goAsync())
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) =
        Widgets.refresh(context, goAsync())
}

/**
 * Keeps widgets current without the app open, on the pacing in [WidgetPacing]: with each new copy
 * the NHL publishes (~20s) while a game they show is live, every 15 minutes at the quietest. Re-armed after restarts and updates.
 */
class WidgetTicker : android.content.BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = Widgets.refresh(context, goAsync())
}

/**
 * Fills every widget. Fed three ways: the 30-minute widget tick (fetches), the app's own
 * scoreboard poll, and the game watcher every 15 s while a followed game is live.
 */
object Widgets {
    private const val LIVE_RED = 0xFFFF4D6D.toInt()
    private const val INK = 0xFFFFFFFF.toInt()
    private const val MUTED = 0xFF8C8C8C.toInt()
    private const val DIM = 0xFF6B6B6B.toInt()
    private const val WARN = 0xFFFFD95E.toInt()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    /** Last play-by-play per game, so a scoreboard-only update can still redraw the board. */
    private val details = java.util.concurrent.ConcurrentHashMap<Long, GameDetail>()
    /** Today's betting odds by game, from the last fetch. */
    @Volatile private var odds: Map<Long, GameOdds> = emptyMap()
    /** When the NHL's next copy of the scoreboard is due, from the last fetch. */
    @Volatile private var freshInMs: Long? = null

    private fun ids(context: Context, cls: Class<*>): IntArray =
        AppWidgetManager.getInstance(context).getAppWidgetIds(ComponentName(context, cls))

    fun any(context: Context) = ids(context, TeamWidget::class.java).isNotEmpty() || ids(context, RinkWidget::class.java).isNotEmpty() ||
        ids(context, ScoresWidget::class.java).isNotEmpty() || ids(context, FantasyWidget::class.java).isNotEmpty()

    /** League standings for records on the matchup board, refreshed every few hours. */
    @Volatile private var standings: List<com.bit128.bitsports.nhl.StandingRow> = emptyList()
    @Volatile private var standingsAt = 0L

    /** Tonight's box-score lines for players on your fantasy lists, from the last fetch. */
    @Volatile private var fantasyLines: Map<Int, com.bit128.bitsports.nhl.StatLine> = emptyMap()

    /** Fetches today's games (and shots for the rink widgets) and redraws everything. */
    fun refresh(context: Context, pending: android.content.BroadcastReceiver.PendingResult? = null) {
        val app = context.applicationContext
        scope.launch {
            try {
                if (!any(app)) { cancelTick(app); return@launch }
                val source = DirectNhlSource()
                val paced = runCatching { source.scoreboardPaced() }.getOrNull()
                freshInMs = paced?.second
                val games = paced?.first
                if (games == null) {
                    // One miss (phone waking up, switching networks) shouldn't leave widgets stale: retry soon.
                    drawAll(app, null)
                    tickAt(app, System.currentTimeMillis() + RETRY_MS)
                    return@launch
                }
                if (PrefsStore(app).load().showOdds && games.any { !it.state.isOver }) {
                    // Only the games a widget shows need in-game odds.
                    val shown = (ids(app, TeamWidget::class.java) + ids(app, RinkWidget::class.java)).toList()
                        .mapNotNull { WidgetPrefs(app).teamFor(it)?.let { t -> gameFor(games, t) } }.distinctBy { it.id }
                    runCatching { source.oddsFor(shown) }.getOrNull()?.let { o ->
                        odds = o
                        // Keep the momentum chart going with the app closed.
                        games.filter { it.state.isLive }.forEach { g -> o[g.id]?.let { OddsHistory.record(app, g, it) } }
                    }
                }
                // No game today for a widget's team: look up its next one (a few times a day).
                val teams = (ids(app, TeamWidget::class.java) + ids(app, RinkWidget::class.java)).toList().mapNotNull { WidgetPrefs(app).teamFor(it) }.toSet() +
                    if (ids(app, ScoresWidget::class.java).isNotEmpty()) AlertScheduler.followedAbbrevs(app) else emptySet()
                for (t in teams) {
                    if (gameFor(games, t) != null) continue
                    val known = UpNext.load(app, t)
                    if (known != null && UpNext.loadLast(app, t) != null && System.currentTimeMillis() - UpNext.fetchedAt(app, t) < 3 * 3600_000L) continue
                    val now = java.time.Instant.now()
                    val week = runCatching { source.nextGames(t) }.getOrNull().orEmpty()
                    // The full season only when this week doesn't have what's needed (a long break).
                    var seasonGames: List<Game>? = null
                    suspend fun season(): List<Game> = seasonGames ?: runCatching { source.season(t) }.getOrNull().orEmpty().map { it.game }.also { seasonGames = it }
                    val next = week.filter { !it.state.isOver && it.startUtc.isAfter(now.minusSeconds(3600)) }.minByOrNull { it.startUtc }
                        ?: season().filter { !it.state.isOver && it.startUtc.isAfter(now) }.minByOrNull { it.startUtc }
                    next?.let { UpNext.save(app, t, it) }
                    // And how the last one went, for the board between games.
                    (week.filter { it.state.isOver }.maxByOrNull { it.startUtc } ?: season().filter { it.state.isOver }.maxByOrNull { it.startUtc })
                        ?.let { UpNext.saveLast(app, t, UpNext.lastText(t, it)) }
                }
                // Game day: records for the matchup board, and how the last meeting went.
                if (System.currentTimeMillis() - standingsAt > 3 * 3600_000L || standings.isEmpty()) {
                    runCatching { source.standings() }.getOrNull()?.let { standings = it; standingsAt = System.currentTimeMillis() }
                }
                for (t in teams) {
                    val tonight = gameFor(games, t)?.takeIf { !it.state.isOver } ?: UpNext.load(app, t)?.takeIf { UpNext.isGameDay(it) } ?: continue
                    val opp = if (tonight.home.abbrev == t) tonight.away.abbrev else tonight.home.abbrev
                    if (UpNext.loadMeeting(app, t, opp, tonight.id) != null) continue
                    val met = runCatching { source.season(t) }.getOrNull().orEmpty().map { it.game }
                        .filter { it.state.isOver && (it.away.abbrev == opp || it.home.abbrev == opp) }.maxByOrNull { it.startUtc }
                    UpNext.saveMeeting(app, t, opp, tonight.id, met?.let { WidgetCards.lastMeeting(t, it) } ?: "FIRST MEETING")
                }
                // The fantasy widget: box scores for games with your list players in them.
                if (ids(app, FantasyWidget::class.java).isNotEmpty()) {
                    val teams = com.bit128.bitsports.fantasy.FantasyStore(app).allPlayers().map { it.team }.toSet()
                    val lines = HashMap<Int, com.bit128.bitsports.nhl.StatLine>()
                    games.filter { (it.away.abbrev in teams || it.home.abbrev in teams) && (it.state.isLive || it.state.isOver) }
                        .forEach { g -> runCatching { source.boxScore(g.id) }.getOrNull()?.let { lines.putAll(it) } }
                    fantasyLines = lines
                }
                val prefs = WidgetPrefs(app)
                (ids(app, RinkWidget::class.java) + ids(app, TeamWidget::class.java)).toList().mapNotNull { prefs.teamFor(it)?.let { t -> gameFor(games, t) } }
                    .filter { it.state.isLive || it.state.isOver }
                    .distinctBy { it.id }
                    .forEach { g -> runCatching { source.playByPlay(g.id) }.getOrNull()?.let { details[g.id] = it } }
                drawAll(app, games)
            } finally {
                pending?.finish()
            }
        }
    }

    /** Redraw from what's already here (the radio started or stopped): no network. */
    fun redraw(context: Context) {
        if (!any(context)) return
        drawAll(context.applicationContext, null)
    }

    /**
     * Under the score: your team's radio call, playing in bitsports from one tap. Shows from
     * before puck drop until the final; tapped while playing, it stops.
     */
    private fun radioButton(context: Context, v: RemoteViews, team: String?, g: Game?) {
        if (team == null || g == null || g.state.isOver || (g.away.abbrev != team && g.home.abbrev != team)) {
            v.setViewVisibility(R.id.radio, View.GONE)
            return
        }
        val station = NhlRadio.forTeam(team, PrefsStore(context).load().radioUrl)
        val stream = station.stream
        val radio = RadioService.state.value
        val on = stream != null && radio.url == stream && radio.status != RadioService.Status.IDLE
        val name = if (station.official) station.name.uppercase() else "RADIO"
        val request = ("widget-radio" + team).hashCode()
        v.setViewVisibility(R.id.radio, View.VISIBLE)
        v.setTextViewText(R.id.radio, when {
            !on -> "♪ LISTEN LIVE · $name"
            radio.status == RadioService.Status.CONNECTING -> "CONNECTING… · $name"
            radio.status == RadioService.Status.PLAYING -> "■ STOP · $name"
            radio.status == RadioService.Status.FAILED -> "↻ TRY AGAIN · $name"
            else -> "▶ PLAY · $name"
        })
        v.setTextColor(R.id.radio, if (on && radio.status == RadioService.Status.PLAYING) LIVE_RED else INK)
        v.setOnClickPendingIntent(R.id.radio, when {
            stream == null -> PendingIntent.getActivity(context, request, Intent(Intent.ACTION_VIEW, Uri.parse(station.url)), PendingIntent.FLAG_IMMUTABLE)
            on && (radio.status == RadioService.Status.PLAYING || radio.status == RadioService.Status.CONNECTING) -> RadioService.stopPending(context, request)
            else -> RadioService.playPending(context, station.name, stream, team, request)
        })
    }

    /** One line under the score: "ODDS EDM +134 · NJD -162 · O/U 6.5", until the final. */
    private fun oddsLine(context: Context, v: RemoteViews, team: String?, g: Game?, text: Boolean = true) {
        val o = g?.let { odds[it.id] }
        if (g == null || o == null || g.state.isOver || !PrefsStore(context).load().showOdds) {
            v.setViewVisibility(R.id.odds, View.GONE)
            v.setViewVisibility(R.id.odds_strip, View.GONE)
            return
        }
        val share = OddsHistory.share(o)
        if (share != null) {
            val (aInk, hInk) = com.bit128.bitsports.ui.TeamInk.pair(g.away.abbrev, g.home.abbrev)
            v.setViewVisibility(R.id.odds_strip, View.VISIBLE)
            v.setImageViewBitmap(R.id.odds_strip, LedBitmaps.render(OddsMeter.strip(g.away.abbrev, g.home.abbrev, aInk, hInk, share), cell = 4))
        } else v.setViewVisibility(R.id.odds_strip, View.GONE)
        // The small team widget has room for the strip only; the wide one adds the prices.
        if (!text && share != null) { v.setViewVisibility(R.id.odds, View.GONE); return }
        v.setViewVisibility(R.id.odds, View.VISIBLE)
        v.setTextViewText(R.id.odds, (if (g.state.isLive) "LIVE " else "ODDS ") + NhlOddsParser.line(o, g.away.abbrev, g.home.abbrev, team))
        v.setTextColor(R.id.odds, if (g.state.isLive) WARN else MUTED)
    }

    /** From the app's scoreboard poll: no network here, just redraw. */
    fun pushScoreboard(context: Context, games: List<Game>) {
        if (!any(context)) return
        drawAll(context.applicationContext, games)
    }

    /** From the game watcher: fresh play-by-play for one game. */
    fun push(context: Context, d: GameDetail) {
        if (!any(context)) return
        details[d.game.id] = d
        drawAll(context.applicationContext, null, override = d.game)
    }

    private var lastGames: List<Game> = emptyList()

    @Synchronized
    private fun drawAll(context: Context, games: List<Game>?, override: Game? = null) {
        if (games != null) lastGames = games
        val list = lastGames.map { if (override != null && it.id == override.id) override else it }
            .let { if (override != null && it.none { g -> g.id == override.id }) it + override else it }
        val manager = AppWidgetManager.getInstance(context)
        val prefs = WidgetPrefs(context)
        ids(context, TeamWidget::class.java).forEach { id ->
            val team = prefs.teamFor(id)
            val tall = (manager.getAppWidgetOptions(id).getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 110)) >= 90
            // The NHL's "today" rolls over in the morning: a next game that's today is game day already.
            val upcoming = team?.takeIf { gameFor(list, it) == null }?.let { UpNext.load(context, it) }
            val game = team?.let { gameFor(list, it) } ?: upcoming?.takeIf { UpNext.isGameDay(it) }
            val next = upcoming?.takeIf { game == null }
            manager.updateAppWidget(id, if (tall) teamLed(context, team, game, next, list, rowsFor(manager, id)) else teamRow(context, team, game, next))
        }
        ids(context, RinkWidget::class.java).forEach { id ->
            val cfg = prefs.load(id)
            val team = prefs.teamFor(id)
            // The NHL's "today" rolls over in the morning: a next game that's today is game day already.
            val upcoming = team?.takeIf { gameFor(list, it) == null }?.let { UpNext.load(context, it) }
            val game = team?.let { gameFor(list, it) } ?: upcoming?.takeIf { UpNext.isGameDay(it) }
            val next = upcoming?.takeIf { game == null }
            manager.updateAppWidget(id, rinkViews(context, team, game, game?.let { details[it.id] }, cfg, next, list,
                rinkRows(manager, id, radio = game != null && !game.state.isOver)))
        }
        val followed = AlertScheduler.followedAbbrevs(context)
        val accent = PrefsStore(context).load().accent.toInt().takeIf { it != 0 } ?: INK
        ids(context, ScoresWidget::class.java).forEach { id ->
            // A day with none of your games: the scoreboard shows what's up next for each of your teams.
            val mineToday = list.any { it.away.abbrev in followed || it.home.abbrev in followed }
            val upcoming = if (mineToday) emptyList() else followed.mapNotNull { UpNext.load(context, it) }.distinctBy { it.id }.sortedBy { it.startUtc }
            manager.updateAppWidget(id, scoresViews(context, manager, id, list, followed, accent, offline = games == null && list.isEmpty(), upcoming))
        }
        ids(context, FantasyWidget::class.java).forEach { id -> manager.updateAppWidget(id, fantasyViews(context, manager, id, list)) }
        scheduleTick(context, list)
    }

    /** How many LED rows fill this widget (it's 128 LEDs across, so its shape decides). */
    private fun rowsFor(manager: AppWidgetManager, id: Int, radio: Boolean = false): Int {
        val o = manager.getAppWidgetOptions(id)
        // The widget's 14dp padding on each side, the 6dp above the board, and the listen-live
        // strip (28dp and its 8dp margin) under it: the board gets exactly what's left.
        val w = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 250).coerceAtLeast(110) - 28
        val h = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 180).coerceAtLeast(60) - 34 - (if (radio) 36 else 0)
        return WidgetCards.rowsFor(w, h)
    }

    /** 4 pixels an LED, or 2 on a very tall board so the picture stays well under the update limit. */
    private fun cellFor(rows: Int) = if (rows > 170) 2 else 4

    /** The rink board's rows, true to the widget's shape even when it's short (the board copes). */
    private fun rinkRows(manager: AppWidgetManager, id: Int, radio: Boolean): Int {
        val o = manager.getAppWidgetOptions(id)
        val w = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 250).coerceAtLeast(110) - 28
        val h = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 180).coerceAtLeast(100) - 34 - (if (radio) 36 else 0)
        return (h.toFloat() / w * 128).toInt().coerceIn(24, 240)
    }

    /**
     * The tall boards: the Matchup before puck drop on game day, Around the league on a day
     * without your team. Null when it's neither (live or final), or nothing's known yet.
     */
    private fun card(context: Context, team: String, g: Game?, next: Game?, games: List<Game>, rows: Int): com.bit128.bitsports.ui.LedGrid? {
        val prefs = PrefsStore(context).load()
        return when {
            g != null && !g.state.isLive && !g.state.isOver -> {
                val opp = if (g.home.abbrev == team) g.away.abbrev else g.home.abbrev
                fun rec(a: String) = standings.firstOrNull { it.abbrev == a }?.record
                val share = odds[g.id]?.takeIf { prefs.showOdds }?.let { OddsHistory.share(it) }
                WidgetCards.matchup(g, rec(g.away.abbrev), rec(g.home.abbrev), UpNext.loadMeeting(context, team, opp, g.id), share,
                    WidgetCards.countdownText(g.startUtc), rows)
            }
            g == null -> WidgetCards.aroundTheLeague(team, next, games, AlertScheduler.followedAbbrevs(context), prefs.accent.toInt(), rows)
            else -> null
        }
    }

    /** Frames into a flipper: each LED board its own image. */
    private fun flipper(context: Context, v: RemoteViews, frames: List<com.bit128.bitsports.ui.LedGrid>, cell: Int) {
        v.removeAllViews(R.id.frames)
        // Every frame rides in one update, which Android caps near 1 MB: halve the pixels
        // (the launcher scales them back up) when the frames together would come close.
        val bytes = frames.sumOf { it.cols * it.rows } * cell * cell * 2L
        val c = if (bytes > 650_000) maxOf(2, cell / 2) else cell
        frames.forEach { g ->
            val f = RemoteViews(context.packageName, R.layout.widget_frame)
            f.setImageViewBitmap(R.id.frame, LedBitmaps.render(g, cell = c))
            v.addView(R.id.frames, f)
        }
    }

    /** The team widget as a little arena scoreboard in a team-colour frame, flipping by itself. */
    private fun teamLed(context: Context, team: String?, g: Game?, next: Game?, games: List<Game>, rows: Int): RemoteViews {
        val v = RemoteViews(context.packageName, R.layout.widget_team_led)
        v.setOnClickPendingIntent(android.R.id.background, open(context, g ?: next))
        val accent = PrefsStore(context).load().accent.toInt()
        val frames = if (team == null) listOf(com.bit128.bitsports.messageBoard("BITSPORTS", "ADD A TEAM", "IN THE APP", accent))
        else {
            val last = g?.let { details[it.id] }?.let { GameAnalysis.goals(it).lastOrNull() }
            val share = g?.let { odds[it.id] }?.takeIf { PrefsStore(context).load().showOdds }?.let { OddsHistory.share(it) }
            // Before puck drop and between games, one tall board fills the widget; live and final, the flipping scoreboard.
            card(context, team, g, next, games, rows)?.let { listOf(it) } ?: WidgetBoards.team(team, g, next, last, share, accent, last = UpNext.loadLast(context, team))
        }
        flipper(context, v, frames, cell = 4)
        radioButton(context, v, team, g)
        return v
    }

    /** Each fantasy list as a board, as many player rows as the widget's height fits. */
    private fun fantasyViews(context: Context, manager: AppWidgetManager, id: Int, games: List<Game>): RemoteViews {
        val v = RemoteViews(context.packageName, R.layout.widget_fantasy)
        v.setOnClickPendingIntent(android.R.id.background, PendingIntent.getActivity(context, 77,
            Intent(context, MainActivity::class.java).putExtra(AlertNotifier.EXTRA_FANTASY, true), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        val store = com.bit128.bitsports.fantasy.FantasyStore(context)
        val lists = store.lists().filter { it.players.isNotEmpty() }
        val live = games.count { gm -> lists.any { l -> l.players.any { it.team == gm.away.abbrev || it.team == gm.home.abbrev } } && gm.state.isLive }
        v.setTextViewText(R.id.status, if (lists.isEmpty()) "FANTASY · MAKE A LIST IN THE APP" else if (live > 0) "FANTASY · ■ $live LIVE" else "FANTASY · TONIGHT")
        val o = manager.getAppWidgetOptions(id)
        val w = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 250).coerceAtLeast(110) - 20
        val h = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 180).coerceAtLeast(60) - 40
        val rows = (((h.toFloat() / w * HockeyBoard.COLS) - 11) / 9).toInt().coerceIn(2, 12)
        val frames = lists.map { WidgetBoards.fantasy(com.bit128.bitsports.fantasy.FantasyNight.night(it, games, fantasyLines, store.scoring()), rows) }
        flipper(context, v, frames, cell = 4)
        return v
    }

    // ---------- live ticking ----------

    private fun tickIntent(context: Context) = PendingIntent.getBroadcast(
        context, 128, Intent(context, WidgetTicker::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** The games some widget is showing right now. */
    private fun watched(context: Context, games: List<Game>): List<Game> {
        if (ids(context, ScoresWidget::class.java).isNotEmpty()) return games
        val fantasyTeams = if (ids(context, FantasyWidget::class.java).isNotEmpty())
            com.bit128.bitsports.fantasy.FantasyStore(context).allPlayers().map { it.team }.toSet() else emptySet()
        val prefs = WidgetPrefs(context)
        val teams = (ids(context, TeamWidget::class.java).toList() + ids(context, RinkWidget::class.java).toList()).mapNotNull { prefs.teamFor(it) }.toSet()
        return games.filter { it.away.abbrev in teams || it.home.abbrev in teams || it.away.abbrev in fantasyTeams || it.home.abbrev in fantasyTeams }
    }

    private const val RETRY_MS = 2 * 60_000L

    /**
     * While any widget exists there's always a next refresh: right after each new NHL copy (~20s)
     * while a game it shows is live, every minute in the half hour before puck drop, at puck drop for a game later today,
     * and every 15 minutes otherwise (so finals and tomorrow's schedule turn up without the app).
     */
    private fun scheduleTick(context: Context, games: List<Game>) {
        if (!any(context)) { cancelTick(context); return }
        tickAt(context, WidgetPacing.next(System.currentTimeMillis(), watched(context, games), freshInMs))
    }

    private fun tickAt(context: Context, at: Long) {
        val am = context.getSystemService(AlarmManager::class.java)
        if (AlertScheduler.canExact(context)) am.setExactAndAllowWhileIdle(AlarmManager.RTC, at, tickIntent(context))
        else am.setAndAllowWhileIdle(AlarmManager.RTC, at, tickIntent(context))
    }

    private fun cancelTick(context: Context) = context.getSystemService(AlarmManager::class.java).cancel(tickIntent(context))

    fun gameFor(games: List<Game>, team: String): Game? =
        games.filter { it.away.abbrev == team || it.home.abbrev == team }.minByOrNull { if (it.state.isLive) 0 else 1 }

    // ---------- views ----------

    private fun open(context: Context, game: Game?): PendingIntent = if (game != null) AlertNotifier.openGameIntent(context, game.id)
    else PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)

    private fun crest(v: RemoteViews, c1: Int, c2: Int, abbrev: String?) {
        val t = abbrev?.let { NhlTeams.byAbbrev(it) }
        v.setInt(c1, "setBackgroundColor", (t?.colors?.first ?: 0xFF3A3A3A).toInt())
        v.setInt(c2, "setBackgroundColor", (t?.colors?.second ?: 0xFF6B6B6B).toInt())
    }

    /** "■ LIVE", "FINAL/OT", "INT · 2ND" or the puck-drop time, and its colour. */
    private fun status(g: Game): Pair<String, Int> = when {
        g.state.isLive && g.clock?.inIntermission != true -> "■ LIVE" to LIVE_RED
        g.state.isLive -> "INT" to MUTED
        g.state.isOver -> ScoreFormat.status(g) to MUTED
        else -> "TONIGHT" to MUTED
    }

    private fun clockLine(g: Game): String {
        val c = g.clock
        val shots = if (g.away.sog != null) "Shots ${g.away.sog}–${g.home.sog}" else null
        val clock = when {
            c == null || !g.state.isLive -> null
            c.inIntermission -> "After the " + AlertPlanner.periodLabel(c.period, c.periodType)
            else -> AlertPlanner.periodLabel(c.period, c.periodType) + " " + c.timeRemaining
        }
        return listOfNotNull(clock, Strengths.banner(g)?.text, shots).joinToString(" · ")
    }

    private fun teamRow(context: Context, team: String?, g: Game?, next: Game? = null): RemoteViews {
        val v = RemoteViews(context.packageName, R.layout.widget_team_row)
        v.setOnClickPendingIntent(android.R.id.background, open(context, g))
        crest(v, R.id.crest_c1, R.id.crest_c2, team)
        v.setTextViewText(R.id.team, team ?: "BITSPORTS")
        v.setTextColor(R.id.status, MUTED)
        when {
            team == null -> { v.setTextViewText(R.id.score_line, "Add a team"); v.setTextViewText(R.id.status, "") }
            g == null && next != null -> {
                val opp = if (next.home.abbrev == team) "VS " + next.away.abbrev else "@ " + next.home.abbrev
                v.setTextViewText(R.id.score_line, "NEXT $opp")
                v.setTextViewText(R.id.status, UpNext.whenText(next.startUtc))
            }
            g == null -> { v.setTextViewText(R.id.score_line, "Up next"); v.setTextViewText(R.id.status, "") }
            !g.state.isLive && !g.state.isOver -> {
                val opp = if (g.home.abbrev == team) "VS " + g.away.abbrev else "@ " + g.home.abbrev
                v.setTextViewText(R.id.score_line, opp)
                v.setTextViewText(R.id.status, "GAME DAY " + ScoreFormat.status(g))
                v.setTextColor(R.id.status, WARN)
            }
            else -> {
                val home = g.home.abbrev == team
                val opp = if (home) g.away.abbrev else g.home.abbrev
                v.setTextViewText(R.id.score_line, "${(if (home) g.home.score else g.away.score) ?: 0}–${(if (home) g.away.score else g.home.score) ?: 0} $opp")
                val live = g.state.isLive && g.clock?.inIntermission != true
                v.setTextViewText(R.id.status, if (live) "■ " + clockLine(g).substringBefore(" · ").uppercase() else status(g).first)
                if (live) v.setTextColor(R.id.status, LIVE_RED)
            }
        }
        return v
    }

    private fun scoresViews(
        context: Context, manager: AppWidgetManager, id: Int, games: List<Game>, followed: Set<String>, accent: Int, offline: Boolean,
        upcoming: List<Game> = emptyList(),
    ): RemoteViews {
        val v = RemoteViews(context.packageName, R.layout.widget_scores)
        v.setOnClickPendingIntent(android.R.id.background, open(context, null))
        val ordered = if (upcoming.isNotEmpty()) upcoming + ScoreFormat.order(games, followed) else ScoreFormat.order(games, followed)
        val live = games.count { it.state.isLive }
        v.setTextViewText(R.id.status, when {
            offline -> "OFFLINE"
            live > 0 -> "■ $live LIVE"
            games.isEmpty() -> ""
            else -> "${games.size} GAMES"
        })
        v.setTextColor(R.id.status, if (live > 0) LIVE_RED else MUTED)
        if (upcoming.isNotEmpty()) {
            // None of your games today: your teams' next games, with the day.
            v.setTextViewText(R.id.status, "UP NEXT · " + UpNext.whenText(upcoming.first().startUtc).substringBefore(' '))
        }
        // How many rows fit: the board keeps 128 LEDs across, so its height in LEDs follows the widget's shape.
        val o = manager.getAppWidgetOptions(id)
        val w = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 250).coerceAtLeast(110) - 28
        val h = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 180).coerceAtLeast(60) - 52
        val maxGames = ((h.toFloat() / w * ScoreboardLeds.COLS + 2) / ScoreboardLeds.ROW_H).toInt().coerceIn(1, 16)
        val grid = ScoreboardLeds.build(ordered, followed, accent, maxGames)
        v.setImageViewBitmap(R.id.board, LedBitmaps.render(grid))
        v.setTextViewText(R.id.more, if (ordered.size > maxGames) "+${ordered.size - maxGames} more · tap for all" else "")
        return v
    }

    private fun rinkViews(context: Context, team: String?, g: Game?, d: GameDetail?, cfg: WidgetConfig, next: Game? = null,
                          games: List<Game> = emptyList(), rows: Int = 104): RemoteViews {
        val v = RemoteViews(context.packageName, R.layout.widget_rink)
        v.setOnClickPendingIntent(android.R.id.background, open(context, g ?: next))
        val shown = g ?: next
        val awayAbbrev = shown?.away?.abbrev ?: team
        val homeAbbrev = shown?.home?.abbrev
        crest(v, R.id.away_c1, R.id.away_c2, awayAbbrev)
        crest(v, R.id.home_c1, R.id.home_c2, homeAbbrev)
        v.setTextViewText(R.id.away_abbrev, awayAbbrev ?: "")
        v.setTextViewText(R.id.home_abbrev, homeAbbrev ?: "")
        v.setViewVisibility(R.id.home_c1, if (homeAbbrev == null) View.GONE else View.VISIBLE)
        v.setViewVisibility(R.id.home_c2, if (homeAbbrev == null) View.GONE else View.VISIBLE)
        // Before puck drop (game day or up next) the board is the arena jumbotron, not an empty rink.
        val pregame = shown != null && !shown.state.isLive && !shown.state.isOver
        when {
            g == null && next != null -> {
                v.setTextViewText(R.id.score, "NEXT")
                v.setTextViewText(R.id.status, "UP NEXT · " + UpNext.whenText(next.startUtc))
                v.setTextColor(R.id.status, MUTED)
                v.setTextViewText(R.id.shots, UpNext.inText(next.startUtc).uppercase())
                v.setTextColor(R.id.shots, MUTED)
            }
            g == null -> {
                v.setTextViewText(R.id.score, if (team == null) "ADD A TEAM" else "UP NEXT")
                v.setTextViewText(R.id.status, if (team == null) "Follow an NHL team in bitsports" else "Looking up the next game")
                v.setTextColor(R.id.status, MUTED)
                v.setTextViewText(R.id.shots, "")
            }
            !g.state.isLive && !g.state.isOver -> {
                v.setTextViewText(R.id.score, "VS")
                v.setTextViewText(R.id.status, "GAME DAY · PUCK DROP " + ScoreFormat.status(g))
                v.setTextColor(R.id.status, WARN)
                v.setTextViewText(R.id.shots, UpNext.inText(g.startUtc).uppercase())
                v.setTextColor(R.id.shots, MUTED)
            }
            else -> {
                v.setTextViewText(R.id.score, "${g.away.score ?: 0}–${g.home.score ?: 0}")
                val live = g.state.isLive && g.clock?.inIntermission != true
                val clock = g.clock?.let { AlertPlanner.periodLabel(it.period, it.periodType).uppercase() + " " + it.timeRemaining }
                v.setTextViewText(R.id.status, when {
                    live -> "■ LIVE " + (clock ?: "")
                    g.state.isLive -> "INT · " + (g.clock?.let { AlertPlanner.periodLabel(it.period, it.periodType).uppercase() } ?: "")
                    else -> ScoreFormat.status(g)
                })
                v.setTextColor(R.id.status, if (live) LIVE_RED else MUTED)
                val banner = Strengths.banner(g)
                v.setTextViewText(R.id.shots, banner?.text ?: if (g.away.sog != null) "SHOTS ${g.away.sog}–${g.home.sog}" else "")
                v.setTextColor(R.id.shots, if (banner != null) WARN else MUTED)
            }
        }
        if (pregame) {
            // Before puck drop the LED board says it all: no text header repeating it.
            v.setViewVisibility(R.id.header, View.GONE)
            v.setViewVisibility(R.id.status_row, View.GONE)
            val accent = PrefsStore(context).load().accent.toInt()
            // Game day: the heat-map board from the morning on (VS and the countdown over the empty
            // rink); a day off: Around the league.
            val board = if (g != null && team != null) {
                val opp = if (g.home.abbrev == team) g.away.abbrev else g.home.abbrev
                val station = com.bit128.bitsports.nhl.NhlRadio.forTeam(team, PrefsStore(context).load().radioUrl)
                val on = station.stream != null && RadioService.state.value.let { it.url == station.stream && it.status == RadioService.Status.PLAYING }
                LiveCards.heat(g, null, rows, radioOn = on, below = UpNext.loadMeeting(context, team, opp, g.id), fine = cellFor(rows))
            } else team?.let { card(context, it, g, next, games, rows.coerceAtLeast(40)) } ?: HockeyBoard.build(HockeyBoard.input(shown!!, accent))
            v.setImageViewBitmap(R.id.board, LedBitmaps.render(board, cell = cellFor(rows), dots = cfg.board == "dots"))
            // The matchup board carries the odds itself.
            v.setViewVisibility(R.id.odds, View.GONE)
            v.setViewVisibility(R.id.odds_strip, View.GONE)
            radioButton(context, v, team, g)
            return v
        }
        if (g == null) {
            // Nothing known yet (no game today and the next one not looked up): the empty rink.
            v.setImageViewBitmap(R.id.board, LedBitmaps.render(com.bit128.bitsports.ui.PixelRink.copy().also { it.detail = com.bit128.bitsports.ui.LedGrid.Detail(com.bit128.bitsports.ui.PixelRink.render(512, 216), 0, 0, 4) }, cell = 4, dots = cfg.board == "dots"))
            radioButton(context, v, team, null)
            return v
        }
        // Live and final: one LED board, the score and clock over the shot heat map, as tall as the
        // widget less the listen-live strip under it.
        v.setViewVisibility(R.id.header, View.GONE)
        v.setViewVisibility(R.id.status_row, View.GONE)
        v.setViewVisibility(R.id.odds, View.GONE)
        v.setViewVisibility(R.id.odds_strip, View.GONE)
        val only = if (cfg.heat == "mine") team else null
        val station = team?.let { com.bit128.bitsports.nhl.NhlRadio.forTeam(it, PrefsStore(context).load().radioUrl) }
        val radioOn = station?.stream != null && RadioService.state.value.let { it.url == station.stream && it.status == RadioService.Status.PLAYING }
        v.setImageViewBitmap(R.id.board, LedBitmaps.render(LiveCards.heat(g!!, d, rows, only, radioOn, fine = cellFor(rows)), cell = cellFor(rows), dots = cfg.board == "dots"))
        radioButton(context, v, team, g)
        return v
    }
}

/** When widgets next refresh, from the games they show. Pure, so the pacing is tested. */
object WidgetPacing {
    /** Live without cache timing: the NHL's own refresh period. */
    private const val LIVE_MS = 20_000L
    private const val SOON_MS = 60_000L
    private const val IDLE_MS = 15 * 60_000L

    /** [freshInMs]: when the NHL publishes its next copy; live widgets land just after it, like the app. */
    fun next(now: Long, shown: List<Game>, freshInMs: Long? = null): Long {
        if (shown.any { it.state.isLive }) return now + (freshInMs ?: LIVE_MS)
        val upcoming = shown.filter { !it.state.isOver && it.scheduleOk }.map { it.startUtc.toEpochMilli() }.filter { it > now - 30 * 60_000L }
        val soonest = upcoming.minOrNull()
        return when {
            soonest == null -> now + IDLE_MS
            soonest - now <= 30 * 60_000L -> now + SOON_MS // includes a game that should have started but isn't live yet
            else -> minOf(soonest - 30 * 60_000L, now + IDLE_MS) // wake as the half-hour-before window opens
        }
    }
}
