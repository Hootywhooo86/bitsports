package com.bit128.bitsports.radio

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.bit128.bitsports.MainActivity
import com.bit128.bitsports.PrefsStore
import com.bit128.bitsports.R
import com.bit128.bitsports.alerts.AlertLog
import com.bit128.bitsports.alerts.AlertScheduler
import com.bit128.bitsports.nhl.NhlRadio
import com.bit128.bitsports.widget.Widgets
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Live radio inside bitsports: the station's own stream (the same one its website's play button
 * uses), played by ExoPlayer with the screen off. A media3 session puts it on the lock screen and
 * in the media controls, and lets Bluetooth buttons, Android Auto and a watch play, pause and stop
 * it; Android Auto can also browse your teams' stations. A dropped connection reconnects on its
 * own; a phone call or another app's audio pauses it, and unplugging headphones pauses it.
 *
 * The app's own buttons (game screen, mini scoreboard, Live Update, widgets) still drive it with
 * the PLAY / STOP / TOGGLE intents below. The service is exported so media controllers can bind
 * to it, so those intents carry a per-install token: another app can't make bitsports stream
 * something by sending one.
 */
@OptIn(UnstableApi::class)
class RadioService : MediaLibraryService() {
    enum class Status { IDLE, CONNECTING, PLAYING, PAUSED, FAILED }
    data class State(val status: Status = Status.IDLE, val station: String? = null, val url: String? = null, val team: String? = null)

    companion object {
        private const val ACTION_PLAY = "com.bit128.bitsports.radio.PLAY"
        private const val ACTION_STOP = "com.bit128.bitsports.radio.STOP"
        private const val ACTION_TOGGLE = "com.bit128.bitsports.radio.TOGGLE"
        private const val EXTRA_TOKEN = "token"
        private const val CHANNEL = "radio"
        private const val NOTIFICATION_ID = 7_880
        private const val ROOT = "root"
        private const val STOP_COMMAND = "com.bit128.bitsports.radio.STOP_SESSION"
        private val RETRY_MS = longArrayOf(1_000, 3_000, 6_000, 12_000, 20_000)

        private val _state = MutableStateFlow(State())
        val state: StateFlow<State> = _state

        /** A random per-install secret: only intents bitsports built itself carry it. */
        private fun token(context: Context): String {
            val p = context.applicationContext.getSharedPreferences("bitsports.radio", Context.MODE_PRIVATE)
            return p.getString("token", null) ?: java.util.UUID.randomUUID().toString().also { p.edit().putString("token", it).apply() }
        }

        private fun command(context: Context, action: String): Intent =
            Intent(context, RadioService::class.java).setAction(action).putExtra(EXTRA_TOKEN, token(context))

        fun playIntent(context: Context, station: String, url: String, team: String?): Intent =
            command(context, ACTION_PLAY).putExtra("station", station).putExtra("url", url).putExtra("team", team)

        fun play(context: Context, station: String, url: String, team: String?) {
            context.startForegroundService(playIntent(context, station, url, team))
        }

        fun stop(context: Context) {
            if (_state.value.status == Status.IDLE) return
            context.startService(command(context, ACTION_STOP))
        }

        /** Pause while playing, play (live again) while paused or after a failure. */
        fun toggle(context: Context) {
            if (_state.value.status == Status.IDLE) return
            context.startService(command(context, ACTION_TOGGLE))
        }

        /** For a widget button: stops the radio. */
        fun stopPending(context: Context, request: Int): PendingIntent =
            PendingIntent.getService(context, request, command(context, ACTION_STOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

        /** For a notification button: plays from the shade without opening the app. */
        fun playPending(context: Context, station: String, url: String, team: String?, request: Int): PendingIntent =
            PendingIntent.getForegroundService(context, request, playIntent(context, station, url, team),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

        /** The stations Android Auto and other controllers can pick: your teams' radio calls that have a stream. */
        internal fun stations(context: Context): List<Triple<String, NhlRadio.Station, String>> {
            val custom = PrefsStore(context).load().radioUrl
            return AlertScheduler.followedAbbrevs(context).sorted().mapNotNull { abbrev ->
                val s = NhlRadio.forTeam(abbrev, custom)
                s.stream?.let { Triple(abbrev, s, it) }
            }
        }
    }

    private val main = Handler(Looper.getMainLooper())
    private var exo: ExoPlayer? = null
    private var player: LivePlayer? = null
    private var session: MediaLibrarySession? = null
    private var tries = 0
    private var failed = false

    /**
     * Live radio has no seeking, skipping or rewinding, and play after a pause jumps back to
     * what's on air now rather than where you paused.
     */
    private inner class LivePlayer(p: ExoPlayer) : ForwardingPlayer(p) {
        private var userPaused = false
        override fun getAvailableCommands(): Player.Commands = super.getAvailableCommands().buildUpon()
            .removeAll(Player.COMMAND_SEEK_TO_PREVIOUS, Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM, Player.COMMAND_SEEK_TO_NEXT,
                Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM, Player.COMMAND_SEEK_BACK, Player.COMMAND_SEEK_FORWARD, Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)
            .build()
        override fun isCommandAvailable(command: Int): Boolean = availableCommands.contains(command)
        override fun pause() { userPaused = true; super.pause() }
        override fun play() {
            if (userPaused || failed || playbackState == Player.STATE_IDLE || playbackState == Player.STATE_ENDED) {
                userPaused = false; failed = false; tries = 0
                seekToDefaultPosition()
                prepare()
            }
            super.play()
        }
        override fun stop() { stopAll() }
    }

    override fun onCreate() {
        super.onCreate()
        val audio = AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_SPEECH).build()
        val e = ExoPlayer.Builder(this)
            .setAudioAttributes(audio, /* handleAudioFocus = */ true) // calls and other apps pause it, then it resumes
            .setHandleAudioBecomingNoisy(true) // headphones out: don't blast the room
            .setWakeMode(C.WAKE_MODE_NETWORK) // screen off, Wi-Fi kept up
            .build()
        e.addListener(listener)
        exo = e
        val p = LivePlayer(e)
        player = p
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE)
        session = MediaLibrarySession.Builder(this, p, callback)
            .setSessionActivity(open)
            .setCustomLayout(ImmutableList.of(stopButton()))
            .build()
            // Playback usually starts from the app's own buttons, before any controller connects:
            // add the session now so media3 posts the notification and keeps the service foreground.
            .also { addSession(it) }
        setMediaNotificationProvider(DefaultMediaNotificationProvider.Builder(this)
            .setChannelId(CHANNEL).setChannelName(R.string.radio_channel_name).setNotificationId(NOTIFICATION_ID).build()
            .apply { setSmallIcon(R.drawable.ic_stat_puck) })
    }

    private fun stopButton() = CommandButton.Builder()
        .setDisplayName("Stop")
        .setIconResId(R.drawable.ic_radio_stop)
        .setSessionCommand(SessionCommand(STOP_COMMAND, Bundle.EMPTY))
        .build()

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = session

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val ours = intent?.getStringExtra(EXTRA_TOKEN) == token(this)
        when (if (ours) intent?.action else null) {
            ACTION_PLAY -> {
                val url = intent!!.getStringExtra("url")
                if (url == null) { placeholderThenStop(); return START_NOT_STICKY }
                foregroundNow(intent.getStringExtra("station") ?: "Radio")
                start(url, intent.getStringExtra("station") ?: "Radio", intent.getStringExtra("team"))
            }
            ACTION_TOGGLE -> when {
                _state.value.url == null -> stopAll() // the service was gone: nothing to play
                _state.value.status == Status.PLAYING || _state.value.status == Status.CONNECTING -> player?.pause()
                else -> player?.play()
            }
            ACTION_STOP -> stopAll()
            // Media buttons and controllers go to media3.
            else -> return super.onStartCommand(intent, flags, startId).also {
                if (intent?.action in setOf(ACTION_PLAY, ACTION_TOGGLE, ACTION_STOP)) placeholderThenStop()
            }
        }
        return START_NOT_STICKY
    }

    /**
     * Foreground straight away, as Android requires of a foreground start; media3's own media
     * notification (same id) replaces this within moments.
     */
    private fun foregroundNow(title: String) {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.radio_channel_name), NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) })
        val n = Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_stat_puck)
            .setContentTitle(title).setContentText("Connecting…").setOngoing(true).build()
        runCatching {
            if (Build.VERSION.SDK_INT >= 29) startForeground(NOTIFICATION_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
            else startForeground(NOTIFICATION_ID, n)
        }
    }

    /** A foreground start that turns out to have nothing to play still has to show something first. */
    private fun placeholderThenStop() {
        if (_state.value.status != Status.IDLE) return
        foregroundNow("Radio")
        stopAll()
    }

    private fun item(url: String, station: String, team: String?, id: String = url): MediaItem = MediaItem.Builder()
        .setMediaId(id)
        .setUri(Uri.parse(url))
        .setMediaMetadata(MediaMetadata.Builder()
            .setTitle(station)
            .setArtist("Live" + (team?.let { " · $it radio" } ?: ""))
            .setStation(station)
            .setIsPlayable(true).setIsBrowsable(false)
            .setMediaType(MediaMetadata.MEDIA_TYPE_RADIO_STATION)
            .build())
        .build()

    private fun start(url: String, station: String, team: String?) {
        val p = player ?: return
        _state.value = State(Status.CONNECTING, station, url, team)
        Widgets.redraw(this)
        tries = 0; failed = false
        p.setMediaItem(item(url, station, team))
        p.prepare()
        p.play()
    }

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = publish()

        override fun onPlayerError(error: PlaybackException) = retry(error.errorCodeName)

        override fun onPlaybackStateChanged(playbackState: Int) {
            // A live stream never "ends": it means the connection dropped.
            if (playbackState == Player.STATE_ENDED && _state.value.url != null) retry("stream ended")
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            // A controller (Android Auto, a watch) picked a station: follow it.
            val m = mediaItem ?: return
            val url = m.localConfiguration?.uri?.toString() ?: return
            if (url != _state.value.url) {
                _state.value = State(Status.CONNECTING, m.mediaMetadata.title?.toString() ?: "Radio", url, m.mediaMetadata.artist?.toString()
                    ?.substringAfter("· ", "")?.substringBefore(" radio")?.ifBlank { null })
                tries = 0; failed = false
            }
        }
    }

    /** A live stream that drops or errors gets a few quick reconnects before it counts as lost. */
    private fun retry(why: String) {
        if (tries >= RETRY_MS.size) {
            failed = true
            AlertLog(this).failed("Radio: lost the station ($why)", null)
            publish()
            return
        }
        main.postDelayed({
            val e = exo ?: return@postDelayed
            if (_state.value.url != null && !failed) { e.seekToDefaultPosition(); e.prepare(); e.play() }
        }, RETRY_MS[tries++])
        publish()
    }

    /** The app, widgets and Now Playing bar follow the player. */
    private fun publish() {
        val e = exo ?: return
        val s = _state.value
        if (s.url == null) return
        val status = when {
            failed -> Status.FAILED
            e.isPlaying -> Status.PLAYING
            e.playerError != null || (e.playWhenReady && (e.playbackState == Player.STATE_BUFFERING || e.playbackState == Player.STATE_IDLE)) -> Status.CONNECTING
            else -> Status.PAUSED
        }
        if (status == Status.PLAYING) tries = 0
        if (status != s.status) {
            _state.value = s.copy(status = status)
            Widgets.redraw(this)
        }
    }

    private val callback = object : MediaLibrarySession.Callback {
        override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult {
            val commands = MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS.buildUpon()
                .add(SessionCommand(STOP_COMMAND, Bundle.EMPTY)).build()
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session).setAvailableSessionCommands(commands).build()
        }

        override fun onCustomCommand(session: MediaSession, controller: MediaSession.ControllerInfo, customCommand: SessionCommand, args: Bundle): ListenableFuture<SessionResult> {
            if (customCommand.customAction == STOP_COMMAND) stopAll()
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }

        override fun onGetLibraryRoot(session: MediaLibrarySession, browser: MediaSession.ControllerInfo, params: LibraryParams?): ListenableFuture<LibraryResult<MediaItem>> =
            Futures.immediateFuture(LibraryResult.ofItem(MediaItem.Builder().setMediaId(ROOT).setMediaMetadata(
                MediaMetadata.Builder().setTitle("Team radio").setIsBrowsable(true).setIsPlayable(false)
                    .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_RADIO_STATIONS).build()).build(), params))

        override fun onGetChildren(session: MediaLibrarySession, browser: MediaSession.ControllerInfo, parentId: String, page: Int, pageSize: Int, params: LibraryParams?): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
            val items = if (parentId == ROOT) stations(this@RadioService).map { (abbrev, s, url) -> item(url, s.name, abbrev, id = "team:$abbrev") } else emptyList()
            return Futures.immediateFuture(LibraryResult.ofItemList(ImmutableList.copyOf(items), params))
        }

        override fun onGetItem(session: MediaLibrarySession, browser: MediaSession.ControllerInfo, mediaId: String): ListenableFuture<LibraryResult<MediaItem>> {
            val found = resolve(mediaId) ?: return Futures.immediateFuture(LibraryResult.ofError(LibraryResult.RESULT_ERROR_BAD_VALUE))
            return Futures.immediateFuture(LibraryResult.ofItem(found, null))
        }

        /** Controllers send only ids; swap each for the playable item with its stream. */
        override fun onAddMediaItems(mediaSession: MediaSession, controller: MediaSession.ControllerInfo, mediaItems: MutableList<MediaItem>): ListenableFuture<MutableList<MediaItem>> =
            Futures.immediateFuture(mediaItems.mapNotNull { resolve(it.mediaId) }.toMutableList())
    }

    /** Only your teams' stations and what's already playing can be picked from outside the app. */
    private fun resolve(mediaId: String): MediaItem? {
        stations(this).firstOrNull { "team:${it.first}" == mediaId }?.let { (abbrev, s, url) -> return item(url, s.name, abbrev, id = mediaId) }
        val s = _state.value
        return if (s.url != null && mediaId == s.url) item(s.url, s.station ?: "Radio", s.team) else null
    }

    private fun stopAll() {
        main.removeCallbacksAndMessages(null)
        failed = false
        exo?.run { stop(); clearMediaItems() }
        _state.value = State()
        Widgets.redraw(this)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Swiping bitsports away keeps the game on the radio; stopped radio lets the service go.
        if (exo?.playWhenReady != true) stopAll()
    }

    override fun onDestroy() {
        main.removeCallbacksAndMessages(null)
        session?.release(); session = null
        exo?.run { removeListener(listener); release() }
        exo = null; player = null
        if (_state.value.status != Status.IDLE) { _state.value = State(); Widgets.redraw(this) }
        super.onDestroy()
    }
}
