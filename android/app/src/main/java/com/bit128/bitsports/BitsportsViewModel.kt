package com.bit128.bitsports

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bit128.bitsports.ai.AiResult
import com.bit128.bitsports.ai.FamilyAi
import com.bit128.bitsports.ai.RecapPrompt
import com.bit128.bitsports.alerts.AlertPlanner
import com.bit128.bitsports.alerts.AlertScheduler
import com.bit128.bitsports.alerts.LiveHub
import com.bit128.bitsports.alerts.WatchStore
import com.bit128.bitsports.log.How
import com.bit128.bitsports.log.LogEntries
import com.bit128.bitsports.log.LogStore
import com.bit128.bitsports.log.LoggedGame
import com.bit128.bitsports.nhl.DirectNhlSource
import com.bit128.bitsports.nhl.Game
import com.bit128.bitsports.nhl.GameAnalysis
import com.bit128.bitsports.nhl.GameDetail
import com.bit128.bitsports.nhl.GameExtras
import com.bit128.bitsports.nhl.GoalEvent
import com.bit128.bitsports.nhl.NhlSource
import com.bit128.bitsports.nhl.NhlTeams
import com.bit128.bitsports.sports.EspnGame
import com.bit128.bitsports.sports.EspnSource
import com.bit128.bitsports.sports.EspnTeam
import com.bit128.bitsports.sports.League
import com.bit128.bitsports.sports.Leagues
import com.bit128.bitsports.ui.ScoreFormat
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant

const val MAX_PER_SPORT = 4
const val ALL_TAB = "all"
/** Old games to look up each time the app opens, so a long log never floods the feeds. */
private const val MAX_LOG_LOOKUPS = 5
private val EASTERN = java.time.ZoneId.of("America/New_York")

enum class Tab { HOME, SPORTS, FANTASY, LOG, SETTINGS }

/** What a feed's note should say: [text] in warning colour only when the numbers are really stale. */
data class FeedNote(val text: String, val warn: Boolean)

class BitsportsViewModel(
    private val store: TeamsStore,
    private val prefsStore: PrefsStore,
    private val appContext: Context,
    private val source: NhlSource = DirectNhlSource(),
    private val espn: EspnSource = EspnSource(),
) : ViewModel() {
    var teams by mutableStateOf(store.load())
        private set

    var ui by mutableStateOf(prefsStore.load())
        private set

    fun updateUi(p: UiPrefs) {
        val sportsChanged = p.watched != ui.watched
        ui = p
        prefsStore.save(p)
        if (sportsChanged) refreshEspn()
    }

    var tab by mutableStateOf(Tab.HOME)
    var sportsLeague by mutableStateOf<String?>(null)
    /** NHL on the Sports tab: 0 scores, 1 standings, 2 playoffs, 3 leaders. */
    var nhlView by mutableStateOf(0)

    var activeTab by mutableStateOf(ALL_TAB)
        private set

    var addMessage by mutableStateOf("")
        private set

    var newsItems by mutableStateOf<List<NewsItem>>(emptyList())
        private set
    var newsLoading by mutableStateOf(false)
        private set
    var newsError by mutableStateOf<String?>(null)
        private set

    private val cache = HashMap<String, Pair<List<NewsItem>, Long>>()

    // --- NHL scores ---------------------------------------------------------------------------
    var games by mutableStateOf<List<Game>>(emptyList())
        private set
    var gamesLoaded by mutableStateOf(false)
        private set
    var gamesError by mutableStateOf<String?>(null)
        private set
    var gamesFetchedAt by mutableStateOf<Instant?>(null)
        private set
    /** Next game for each followed NHL team that has none today. */
    var nextGames by mutableStateOf<Map<String, Game>>(emptyMap())
        private set
    var standings by mutableStateOf<List<com.bit128.bitsports.nhl.StandingRow>>(emptyList())
        private set
    var leaders by mutableStateOf<List<com.bit128.bitsports.nhl.LeaderBoard>>(emptyList())
        private set
    /** Players closing in on a round number, nearest first. */
    var milestones by mutableStateOf<List<com.bit128.bitsports.nhl.Milestone>>(emptyList())
        private set
    /** The playoffs: the NHL's bracket once it's set, until then ours from the standings. */
    var bracket by mutableStateOf<com.bit128.bitsports.nhl.Bracket?>(null)
        private set
    var leagueError by mutableStateOf<String?>(null)
        private set
    private var leagueAt: Instant? = null
    private var scoreboardFreshInMs: Long? = null
    /** Ticks every few seconds so "updated Ns ago" labels stay current. */
    var now by mutableStateOf(Instant.now())
        private set

    // --- Other leagues (ESPN) -----------------------------------------------------------------
    var espnGames by mutableStateOf<Map<String, List<EspnGame>>>(emptyMap())
        private set
    var espnErrors by mutableStateOf<Map<String, String>>(emptyMap())
        private set
    var espnTeams by mutableStateOf<Map<String, List<EspnTeam>>>(emptyMap())
        private set

    // --- The open game ------------------------------------------------------------------------
    var openGameId by mutableStateOf<Long?>(null)
        private set
    var detail by mutableStateOf<GameDetail?>(null)
        private set
    var extras by mutableStateOf<GameExtras?>(null)
        private set
    var detailError by mutableStateOf<String?>(null)
    /** The open game's betting odds, refreshed with the play-by-play (~20s live). */
    var odds by mutableStateOf<com.bit128.bitsports.nhl.GameOdds?>(null)
    /** How the open game's odds have moved, for the WIN-O-METER's momentum chart. */
    var oddsHistory by mutableStateOf<List<com.bit128.bitsports.nhl.OddsSample>>(emptyList())
        private set
    private var detailJob: Job? = null
    private val seenGoals = HashMap<Long, Set<Int>>()

    /** A goal to celebrate on screen (from the watcher, the open game, or a Customize preview). */
    var goalMoment by mutableStateOf<GoalEvent?>(null)
    /** What makes the goal moment special (hat trick, milestone...), and which side scored. */
    var goalSpecial by mutableStateOf<com.bit128.bitsports.ui.GoalSpecial?>(null)
    /** MoneyPuck's season numbers by team, for the tape (once a day). */
    var tape by mutableStateOf<Map<String, com.bit128.bitsports.nhl.Tape>>(emptyMap())
    private var tapeDay: String? = null

    /** The open game's starting lines, by team, with the units that are new since last game. */
    var startingLines by mutableStateOf<Map<String, Pair<com.bit128.bitsports.nhl.StartingLines, Set<String>>>>(emptyMap())
    private val linesStore = com.bit128.bitsports.nhl.LinesStore(appContext)

    /** A big save or a hit, flashed on the open game's jumbotron. */
    var boardFlash by mutableStateOf<com.bit128.bitsports.ui.HockeyBoard.Flash?>(null)
    /** The final-horn moment, when one of your games ends while you're watching it. */
    var finalMoment by mutableStateOf<com.bit128.bitsports.ui.FinalMoments.Info?>(null)
    /** A goal clip asked for from a notification: plays once its game has loaded. */
    var pendingClip: Int? = null

    /** Goal clips playing in the app, with their LED overlays. */
    var clipReel by mutableStateOf<com.bit128.bitsports.ui.ClipReel?>(null)

    /** Plays [goal]'s clip, then the rest of the game's goals that have one. */
    fun playClips(game: com.bit128.bitsports.nhl.Game, goals: List<GoalEvent>, goal: GoalEvent) {
        val withClips = goals.filter { it.clipUrl != null }
        val i = withClips.indexOfFirst { it.eventId == goal.eventId }
        if (i >= 0) clipReel = com.bit128.bitsports.ui.ClipReel(game, withClips, i)
    }
    var goalScoredHome by mutableStateOf(false)

    val watchStore = WatchStore(appContext)

    fun followedAbbrevs(): Set<String> = teams.mapNotNull { nhlTeamOf(it)?.abbrev }.toSet()
    fun orderedGames(): List<Game> = ScoreFormat.order(games, followedAbbrevs())

    /** Today's NHL games with one of your teams in them, live first. */
    fun favoriteNhlGames(): List<Game> {
        val f = followedAbbrevs()
        return orderedGames().filter { it.away.abbrev in f || it.home.abbrev in f }
    }

    /** Games from other leagues with one of your teams in them. */
    fun favoriteEspnGames(): List<EspnGame> = teams.flatMap { t ->
        val league = Leagues.match(t.sport)?.takeIf { it.path != null } ?: return@flatMap emptyList()
        espnGames[league.key].orEmpty().filter { it.involves(t.team) }
    }.distinctBy { it.id }.sortedWith(compareBy({ it.order }, { it.start }))

    private fun nhlTeamOf(t: FollowedTeam) =
        if (Leagues.match(t.sport).let { it == null || it == Leagues.NHL }) NhlTeams.match(t.team) else null

    private var pollJobs: List<Job> = emptyList()

    init {
        refreshNews()
        viewModelScope.launch { while (true) { now = Instant.now(); delay(5_000) } }
        viewModelScope.launch {
            LiveHub.goals.collect { g -> celebrate(g) } // the watcher only follows your teams
        }
    }

    /**
     * Polls only while the app is on screen. Android cuts a backgrounded app's network, so polling
     * there just piles up failures; coming back refreshes at once instead.
     */
    // --- Fantasy ------------------------------------------------------------------------------

    private val fantasyStore = com.bit128.bitsports.fantasy.FantasyStore(appContext)
    var fantasyLists by mutableStateOf(fantasyStore.lists())
        private set
    var fantasyScoring by mutableStateOf(fantasyStore.scoring())
        private set
    /** Tonight's box-score lines for every player in a game today, by player id. */
    var fantasyLines by mutableStateOf<Map<Int, com.bit128.bitsports.nhl.StatLine>>(emptyMap())
    /** Games in a row with a point, for the streak flames. */
    var fantasyStreaks by mutableStateOf<Map<Int, Int>>(emptyMap())
    var fantasyInjuries by mutableStateOf<List<com.bit128.bitsports.nhl.Injury>>(emptyList())
    var fantasyReport by mutableStateOf<List<com.bit128.bitsports.fantasy.FantasyNight.ListNight>?>(null)
    private var streaksDay: String? = null

    private fun listsChanged() {
        fantasyLists = fantasyStore.lists()
        com.bit128.bitsports.fantasy.FantasyWatch.schedule(appContext)
        viewModelScope.launch { refreshFantasyOnce(force = true) }
    }

    fun createList(name: String) = fantasyStore.create(name).also { listsChanged() }
    fun renameList(id: String, name: String) { fantasyStore.rename(id, name); listsChanged() }
    fun deleteList(id: String) { fantasyStore.delete(id); listsChanged() }
    fun addPlayer(listId: String, p: com.bit128.bitsports.nhl.PlayerRef) { fantasyStore.add(listId, p); listsChanged() }
    fun removePlayer(listId: String, id: Int) { fantasyStore.remove(listId, id); listsChanged() }
    fun setScoring(s: com.bit128.bitsports.fantasy.Scoring) { fantasyStore.setScoring(s); fantasyScoring = s }

    suspend fun searchPlayers(q: String): List<com.bit128.bitsports.nhl.PlayerRef> =
        if (q.trim().length < 2) emptyList() else try { source.searchPlayers(q.trim()) } catch (e: Exception) { emptyList() }

    fun fantasyGames(): List<Game> {
        val teams = fantasyStore.allPlayers().map { it.team }.toSet()
        return games.filter { it.away.abbrev in teams || it.home.abbrev in teams }
    }

    private suspend fun refreshFantasyOnce(force: Boolean = false) {
        val players = fantasyStore.allPlayers()
        if (players.isEmpty()) return
        val lines = HashMap<Int, com.bit128.bitsports.nhl.StatLine>()
        for (g in fantasyGames().filter { it.state.isLive || it.state.isOver }) {
            try { lines.putAll(source.boxScore(g.id)) } catch (e: Exception) { if (e is kotlinx.coroutines.CancellationException) throw e }
        }
        if (lines.isNotEmpty() || force) fantasyLines = lines
        val day = java.time.LocalDate.now().toString()
        if (streaksDay != day || force) {
            val s = HashMap<Int, Int>()
            for (p in players.filter { !it.isGoalie }) {
                try { s[p.id] = source.pointStreak(p.id) } catch (e: Exception) { if (e is kotlinx.coroutines.CancellationException) throw e }
            }
            fantasyStreaks = s
            fantasyInjuries = try { source.injuries() } catch (e: Exception) { if (e is kotlinx.coroutines.CancellationException) throw e; fantasyInjuries }
            streaksDay = day
        }
    }

    /** While the Fantasy tab is open: every ~20 s with a game on, every 2 minutes otherwise. */
    private suspend fun pollFantasy() {
        while (true) {
            if (tab == Tab.FANTASY) refreshFantasyOnce()
            delay(if (tab == Tab.FANTASY && fantasyGames().any { it.state.isLive }) 20_000 else 120_000)
        }
    }

    /** Builds tonight's report for every list and shows it (from the end-of-night alert or on demand). */
    fun showFantasyReport() {
        viewModelScope.launch {
            refreshFantasyOnce()
            val nights = fantasyStore.lists().filter { it.players.isNotEmpty() }
                .map { com.bit128.bitsports.fantasy.FantasyNight.night(it, fantasyGames(), fantasyLines, fantasyScoring) }
                .filter { n -> n.rows.any { it.line != null } }
            com.bit128.bitsports.fantasy.FantasyWatch.reportShown(appContext)
            if (nights.isNotEmpty()) fantasyReport = nights
        }
    }

    /** Who a player skated with most tonight, from the game's shift chart. */
    suspend fun linemates(p: com.bit128.bitsports.nhl.PlayerRef): List<Pair<String, Int>> {
        val g = com.bit128.bitsports.fantasy.FantasyNight.gameFor(p, games)?.takeIf { it.state.isLive || it.state.isOver } ?: return emptyList()
        return try {
            val x = source.extras(g.id)
            com.bit128.bitsports.fantasy.FantasyNight.linemates(x.shifts, p.id, (x.away.goalies + x.home.goalies).map { it.id }.toSet())
        } catch (e: Exception) { emptyList() }
    }

    // --- Game log -----------------------------------------------------------------------------

    private val logStore = LogStore(appContext)
    /** Games you went to or watched, in the order you added them. */
    var gameLog by mutableStateOf(logStore.load())
        private set
    /** The Log tab is showing the list of past games to tick off. */
    var logAdding by mutableStateOf(false)

    fun logged(key: String) = gameLog.firstOrNull { it.key == key }

    private fun setLog(games: List<LoggedGame>) {
        if (games == gameLog) return
        gameLog = games
        logStore.save(games)
    }

    /** Your side is [rooting], or whichever team in it you follow (nobody if that's both or neither). */
    fun logGame(g: LoggedGame, how: How, rooting: String? = null) {
        if (logged(g.key) != null) return
        val sport = com.bit128.bitsports.sports.Leagues.byKey(g.league)?.label ?: g.league
        val mine = listOf(g.away, g.home).filter { isFollowing(it.name, sport) }.singleOrNull()?.abbrev
        setLog(gameLog + g.copy(how = how, rooting = rooting ?: mine))
        if (!g.isFinal) viewModelScope.launch { finishLog() }
    }

    fun updateLog(g: LoggedGame) = setLog(gameLog.map { if (it.key == g.key) g else it })
    fun removeLog(key: String) = setLog(gameLog.filter { it.key != key })

    /** Fills in scores for logged games that have ended since, from the feeds already on screen. */
    private fun fillLog() {
        if (gameLog.all { it.isFinal }) return
        val fresh = (games.filter { it.state.isOver }.map { LogEntries.of(it) } + espnGames.values.flatten().map { LogEntries.of(it) })
            .filter { it.isFinal }.associateBy { it.key }
        setLog(gameLog.map { e -> fresh[e.key]?.takeIf { !e.isFinal }?.let { e.updatedFrom(it) } ?: e })
    }

    /** Games that ended while the app was shut have left the scoreboard, so look those up one by one. */
    private suspend fun finishLog() {
        fillLog()
        val due = gameLog.filter { !it.isFinal && Duration.between(it.start, Instant.now()).toHours() >= 3 }
            .sortedByDescending { it.start }.take(MAX_LOG_LOOKUPS)
        for (e in due) {
            val fresh = try {
                if (e.isNhl) e.id.toLongOrNull()?.let { LogEntries.of(source.playByPlay(it).game) }
                else com.bit128.bitsports.sports.Leagues.byKey(e.league)
                    ?.let { espn.scoreboard(it, e.start.atZone(EASTERN).toLocalDate()) }?.map { LogEntries.of(it) }?.firstOrNull { it.key == e.key }
            } catch (x: Exception) {
                if (x is kotlinx.coroutines.CancellationException) throw x
                null
            }
            // Read the entry again: you may have changed or removed it while the feed answered.
            if (fresh?.isFinal == true) logged(e.key)?.let { updateLog(it.updatedFrom(fresh)) }
        }
    }

    /** A team's finished games from one season, newest first (preseason left out). */
    suspend fun pastNhl(abbrev: String, firstYear: Int): Result<List<LoggedGame>> = feed {
        source.season(abbrev, firstYear).filter { it.gameType != 1 && it.game.state.isOver }.map { LogEntries.of(it) }.sortedByDescending { it.start }
    }

    /** One day's finished games in another league. */
    suspend fun pastEspn(league: League, day: java.time.LocalDate): Result<List<LoggedGame>> = feed {
        espn.scoreboard(league, day).map { LogEntries.of(it) }.filter { it.isFinal }
    }

    private suspend fun <T> feed(block: suspend () -> T): Result<T> = try {
        Result.success(block())
    } catch (e: Exception) {
        if (e is kotlinx.coroutines.CancellationException) throw e
        Result.failure(e)
    }

    fun onForeground() {
        viewModelScope.launch { finishLog() }
        // Opening the app mid-game starts the watcher if the background start was blocked.
        AlertScheduler.refresh(appContext)
        com.bit128.bitsports.calendar.BitcalSync.sync(appContext)
        if (pollJobs.any { it.isActive }) return
        pollJobs = listOf(
            viewModelScope.launch { pollGames() },
            viewModelScope.launch { pollEspn() },
            viewModelScope.launch { pollFantasy() },
        )
        // Last night's Fantasy Report, if it hasn't been seen in the app yet.
        com.bit128.bitsports.fantasy.FantasyWatch.pendingReport(appContext)?.let { showFantasyReport() }
        openGameId?.let { if (detailJob?.isActive != true) openGame(it) }
    }

    fun onBackground() {
        pollJobs.forEach { it.cancel() }
        pollJobs = emptyList()
        detailJob?.cancel()
    }

    private suspend fun pollGames() {
        var failures = 0
        while (true) {
            val ok = refreshGamesOnce()
            failures = if (ok) 0 else failures + 1
            delay(
                when {
                    !ok -> minOf(15_000L * failures, 60_000L) // back off, but never sit on an error for 5 minutes
                    // Live: right after the NHL's next copy, the same moment the widgets refresh.
                    games.any { it.state.isLive } -> scoreboardFreshInMs ?: 15_000
                    games.any { !it.state.isOver && Duration.between(now, it.startUtc).toMinutes() < 20 } -> 60_000
                    else -> 300_000
                }
            )
        }
    }

    fun refreshGames() { viewModelScope.launch { refreshGamesOnce() } }

    private suspend fun refreshGamesOnce(): Boolean {
        val ok = try {
            val (list, freshIn) = source.scoreboardPaced()
            games = list
            scoreboardFreshInMs = freshIn
            gamesFetchedAt = Instant.now()
            gamesError = null
            com.bit128.bitsports.widget.Widgets.pushScoreboard(appContext, games)
            fillLog()
            true
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            gamesError = "Couldn't reach the NHL feed."
            false
        }
        gamesLoaded = true
        if (ok) {
            refreshNextGames()
            if (leagueAt == null || Duration.between(leagueAt, Instant.now()).toMinutes() >= 30) refreshLeagueOnce()
        }
        return ok
    }

    fun refreshLeague() { viewModelScope.launch { refreshLeagueOnce() } }

    /** Teams that moved in their division since an earlier day's standings (+ is up). */
    var rankMoves by mutableStateOf<Map<String, Int>>(emptyMap())

    /** Games on Home whose board has already done its game-day warm-up this session. */
    val warmedUp = HashSet<Long>()

    /** Pull to refresh on Home: scores, standings and news, all at once. */
    suspend fun refreshAll() {
        refreshGamesOnce()
        refreshLeagueOnce()
        refreshNews()
    }

    /** Standings and stat leaders move once a night, so every 30 minutes is plenty. */
    private suspend fun refreshLeagueOnce() {
        try {
            standings = source.standings()
            rankMoves = com.bit128.bitsports.ui.RankMoves.update(appContext, standings)
            leaders = try { source.leaders() } catch (e: java.io.IOException) { leaders }
            leagueAt = Instant.now()
            val playoffs = games.any { (it.id / 10_000) % 100 == 3L }
            milestones = try { source.milestones(playoffs) } catch (e: java.io.IOException) { milestones }
            val set = playoffs || com.bit128.bitsports.nhl.Bracket.seasonDone(standings)
            bracket = (if (set) source.bracket(standings.firstOrNull()?.season?.rem(10_000) ?: 0) else null)
                ?: com.bit128.bitsports.nhl.Bracket.projected(standings)
            leagueError = null
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            leagueError = "Couldn't reach the NHL standings."
        }
    }

    fun standingFor(abbrev: String) = standings.firstOrNull { it.abbrev == abbrev }

    /** For followed teams that aren't playing today: when's the next one? Best effort. */
    private suspend fun refreshNextGames() {
        val today = games.flatMap { listOf(it.away.abbrev, it.home.abbrev) }.toSet()
        val idle = followedAbbrevs() - today
        if (idle.isEmpty()) { nextGames = emptyMap(); return }
        val found = HashMap<String, Game>()
        for (a in idle) {
            val known = nextGames[a]?.takeIf { it.startUtc.isAfter(Instant.now()) }
            val g = known ?: try {
                source.nextGames(a).filter { !it.state.isOver && it.startUtc.isAfter(Instant.now()) }.minByOrNull { it.startUtc }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                null
            }
            if (g != null) found[a] = g
        }
        nextGames = found
    }

    fun nhlNote(): FeedNote {
        val at = gamesFetchedAt
        val err = gamesError
        return when {
            err == null && at != null -> FeedNote(AlertPlanner.staleLabel(at, now) ?: "", false)
            err == null -> FeedNote("", false)
            // Recent numbers on screen and a retry already queued: say so quietly.
            at != null && Duration.between(at, now).toMinutes() < 10 ->
                FeedNote("${AlertPlanner.staleLabel(at, now) ?: "Just updated"} · reconnecting", false)
            else -> FeedNote("Can't reach the NHL feed · retrying", true)
        }
    }

    // --- ESPN leagues -------------------------------------------------------------------------

    /** Leagues to keep fresh: the ones you watch, plus any league one of your teams plays in. */
    private fun neededLeagues(): List<League> {
        val keys = ui.watched + teams.mapNotNull { Leagues.match(it.sport)?.key }
        return Leagues.all.filter { it.key in keys && it.path != null }
    }

    private suspend fun pollEspn() {
        while (true) {
            refreshEspnOnce()
            val live = espnGames.values.flatten().any { it.isLive }
            delay(if (live || espnErrors.isNotEmpty()) 45_000 else 300_000)
        }
    }

    fun refreshEspn() { viewModelScope.launch { refreshEspnOnce() } }

    private suspend fun refreshEspnOnce() {
        val results = coroutineScope {
            neededLeagues().map { l ->
                async {
                    l.key to try {
                        Result.success(espn.scoreboard(l))
                    } catch (e: Exception) {
                        if (e is kotlinx.coroutines.CancellationException) throw e
                        Result.failure(e)
                    }
                }
            }.awaitAll()
        }
        val games = espnGames.toMutableMap()
        val errors = HashMap<String, String>()
        results.forEach { (key, r) ->
            r.onSuccess { games[key] = it }.onFailure { errors[key] = "Couldn't reach the scores feed." }
        }
        espnGames = games
        fillLog()
        espnErrors = errors
    }

    fun loadTeams(league: League) {
        if (league.path == null || espnTeams.containsKey(league.key)) return
        viewModelScope.launch {
            try {
                espnTeams = espnTeams + (league.key to espn.teams(league))
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
            }
        }
    }

    // --- The open game ------------------------------------------------------------------------

    fun openGame(id: Long) {
        if (openGameId != id) {
            detail = null
            extras = null
            odds = null
            startingLines = emptyMap()
            oddsHistory = com.bit128.bitsports.nhl.OddsHistory.get(appContext, id)
        }
        openGameId = id
        detailError = null
        detailJob?.cancel()
        detailJob = viewModelScope.launch {
            var tick = 0
            while (isActive) {
                try {
                    val d = source.playByPlay(id)
                    noticeGoals(d)
                    com.bit128.bitsports.ui.BoardFlashes.detect(detail, d)?.let { boardFlash = it }
                    val wasLive = detail?.game?.let { it.id == d.game.id && it.state.isLive } == true
                    if (wasLive && d.game.state.isOver && (d.game.away.abbrev in followedAbbrevs() || d.game.home.abbrev in followedAbbrevs())) {
                        // The Cup: the last round, and the winner had three wins before tonight.
                        val x = extras
                        val awayWon = (d.game.away.score ?: 0) > (d.game.home.score ?: 0)
                        val before = if (awayWon) x?.seriesAwayWins else x?.seriesHomeWins
                        val cup = com.bit128.bitsports.ui.HockeyBoard.playoffRound(d.game.id) == 4 && before == 3
                        finalMoment = com.bit128.bitsports.ui.FinalMoments.info(d, cup)
                    }
                    detail = d
                    pendingClip?.let { e ->
                        val goals = GameAnalysis.goals(d)
                        goals.firstOrNull { it.eventId == e && it.clipUrl != null }?.let { playClips(d.game, goals, it); pendingClip = null }
                    }
                    detailError = null
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    detailError = "Couldn't reach the NHL feed."
                }
                // Lineups, box score and line changes ride along: every tick live, less often otherwise.
                val live = detail?.game?.state?.isLive == true
                if (live || tick % 4 == 0) {
                    try {
                        extras = source.extras(id)
                    } catch (e: Exception) {
                        if (e is kotlinx.coroutines.CancellationException) throw e
                    }
                }
                // Starting lines: when the game opens, then every ~10 minutes until puck drop.
                val g0 = detail?.game
                if (g0 != null && (tick == 0 || (!g0.state.isLive && !g0.state.isOver && tick % 10 == 0))) {
                    val got = HashMap(startingLines)
                    for (t in listOf(g0.away.abbrev, g0.home.abbrev)) {
                        try { source.startingLines(t)?.let { got[t] = it to linesStore.update(it) } }
                        catch (e: Exception) { if (e is kotlinx.coroutines.CancellationException) throw e }
                    }
                    startingLines = got
                }
                if (tapeDay != java.time.LocalDate.now().toString()) {
                    try { tape = source.tape(); tapeDay = java.time.LocalDate.now().toString() }
                    catch (e: Exception) { if (e is kotlinx.coroutines.CancellationException) throw e }
                }
                if (ui.showOdds && (live || tick % 4 == 0)) {
                    try {
                        source.oddsFor(listOfNotNull(detail?.game))[id]?.let { o ->
                            odds = o
                            detail?.game?.takeIf { !it.state.isOver }?.let { g ->
                                oddsHistory = com.bit128.bitsports.nhl.OddsHistory.record(appContext, g, o)
                            }
                        }
                    } catch (e: Exception) {
                        if (e is kotlinx.coroutines.CancellationException) throw e
                    }
                }
                tick++
                // Live: land on the NHL's next copy (~every 20s) instead of a fixed 15s timer.
                delay(if (live) detail?.freshInMs ?: 15_000 else if (detailError != null) 20_000 else 60_000)
            }
        }
    }

    fun closeGame() {
        detailJob?.cancel()
        detailJob = null
        openGameId = null
        detail = null
        extras = null
    }

    /** New goals for a followed team in the open game get the GOAL moment (first load excluded). */
    private fun noticeGoals(d: GameDetail) {
        val ids = GameAnalysis.goals(d).associateBy { it.eventId }
        val seen = seenGoals[d.game.id]
        seenGoals[d.game.id] = ids.keys
        if (seen == null || !d.game.state.isLive) return
        (ids.keys - seen).mapNotNull { ids[it] }.filter { it.teamAbbrev in followedAbbrevs() }.lastOrNull()?.let { g ->
            val all = ids.values.toList()
            viewModelScope.launch {
                // A career milestone needs the scorer's page; it can't hold the moment up for long.
                val career = g.scorerId?.takeIf { d.game.id.toString().substring(4, 6) == "02" }?.let { id ->
                    kotlinx.coroutines.withTimeoutOrNull(2_500) { source.careerGoals(id, g.scorerTotal ?: return@withTimeoutOrNull null) }
                }
                goalSpecial = com.bit128.bitsports.ui.GoalSpecial.of(g, all, career)
                goalScoredHome = g.teamAbbrev == d.game.home.abbrev
                celebrate(g)
            }
        }
    }

    private var lastCelebrated: Pair<Long, Int>? = null
    private fun celebrate(g: GoalEvent) {
        val key = g.gameId to g.eventId
        if (key == lastCelebrated) return
        lastCelebrated = key
        goalMoment = g
    }

    fun previewGoal(special: com.bit128.bitsports.ui.GoalSpecial? = null) {
        goalSpecial = special
        goalScoredHome = false
        val sample = games.firstOrNull()
        goalMoment = GoalEvent(
            gameId = -1, eventId = (Math.random() * 1e6).toInt(), teamAbbrev = followedAbbrevs().firstOrNull() ?: sample?.home?.abbrev ?: "EDM",
            scorer = "Preview", scorerTotal = null, assists = emptyList(), strength = com.bit128.bitsports.nhl.Strength.EV,
            shotType = null, goalie = null, period = 1, periodType = "REG", timeInPeriod = "00:00", awayScore = 1, homeScore = 0, clipUrl = null,
        )
    }

    fun recapFor(gameId: Long, period: Int): String? = watchStore.recap(gameId, period)

    suspend fun writeRecap(period: Int): AiResult {
        val d = detail ?: return AiResult.Unavailable("failed")
        val (system, user) = RecapPrompt.build(d, period)
        val r = FamilyAi.generate(appContext, system, user)
        if (r is AiResult.Ok) watchStore.saveRecap(d.game.id, period, r.text)
        return r
    }

    // --- Teams + news -------------------------------------------------------------------------

    /** "nhl", "NHL" and "Hockey" are one sport; "Oilers" and "Edmonton Oilers" one team. */
    private fun sameSport(a: String, b: String) =
        slugify(a) == slugify(b) || Leagues.match(a).let { it != null && it == Leagues.match(b) }

    private fun sameTeam(a: FollowedTeam, team: String, sport: String) =
        sameSport(a.sport, sport) && (slugify(a.team) == slugify(team) || NhlTeams.match(a.team).let { it != null && it == NhlTeams.match(team) })

    fun countFor(sport: String) = teams.count { sameSport(it.sport, sport) }

    fun isFollowing(team: String, sport: String) = teams.any { sameTeam(it, team, sport) }

    fun addTeam(team: String, sport: String) {
        addMessage = ""
        if (team.isBlank() || sport.isBlank()) {
            addMessage = "Enter both a team and a sport or league."
            return
        }
        if (isFollowing(team, sport)) {
            addMessage = "$team is already in your $sport list."
            return
        }
        if (countFor(sport) >= MAX_PER_SPORT) {
            addMessage = "$sport is full ($MAX_PER_SPORT of $MAX_PER_SPORT). Remove one to add another."
            return
        }
        teams = teams + FollowedTeam(team.trim(), sport.trim())
        teamsChanged()
    }

    /** One tap in the picker: follow, or unfollow if already followed. */
    fun toggleTeam(team: String, sport: String) {
        val existing = teams.firstOrNull { sameTeam(it, team, sport) }
        if (existing != null) removeTeam(existing) else addTeam(team, sport)
    }

    fun removeTeam(t: FollowedTeam) {
        addMessage = ""
        teams = teams.filter { !(slugify(it.sport) == slugify(t.sport) && slugify(it.team) == slugify(t.team)) }
        if (activeTab == t.key) activeTab = ALL_TAB
        teamsChanged()
    }

    private fun teamsChanged() {
        store.save(teams)
        com.bit128.bitsports.calendar.BitcalSync.sync(appContext, force = true)
        AlertScheduler.refresh(appContext)
        com.bit128.bitsports.widget.Widgets.refresh(appContext)
        refreshNews()
        refreshEspn()
        viewModelScope.launch { refreshNextGames() }
    }

    fun selectTab(key: String) {
        activeTab = key
        refreshNews()
    }

    fun refreshNews() {
        val targets = if (activeTab == ALL_TAB) teams else teams.filter { it.key == activeTab }
        if (targets.isEmpty()) {
            newsItems = emptyList()
            newsError = null
            newsLoading = false
            return
        }
        newsLoading = true
        newsError = null
        viewModelScope.launch {
            val results = targets.map { t ->
                val cached = cache[t.key]
                if (cached != null && System.currentTimeMillis() - cached.second < 10 * 60 * 1000) {
                    NewsResult.Ok(cached.first)
                } else {
                    val r = NewsRepository.fetch(t.team, t.sport)
                    if (r is NewsResult.Ok) cache[t.key] = r.items to System.currentTimeMillis()
                    r
                }
            }
            val oks = results.filterIsInstance<NewsResult.Ok>()
            if (oks.isEmpty() && results.isNotEmpty()) {
                newsError = "Couldn't reach the news service."
                newsItems = emptyList()
            } else {
                newsItems = oks.flatMap { it.items }.sortedByDescending { it.publishedAt ?: "" }
                newsError = null
            }
            newsLoading = false
        }
    }
}
