package com.bit128.bitsports

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import com.bit128.bitsports.ui.PixelClock
import com.bit128.bitsports.ui.Sfx
import com.bit128.bitsports.ui.rememberFeel
import com.bit128.bitsports.ui.rememberReducedMotion
import kotlinx.coroutines.delay
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.bit128.bitsports.alerts.AlertNotifier
import com.bit128.bitsports.alerts.AlertScheduler
import com.bit128.bitsports.nhl.NhlTeams
import com.bit128.bitsports.ui.GameScreen
import com.bit128.bitsports.ui.GoalMoment
import com.bit128.bitsports.ui.FinalMoment
import com.bit128.bitsports.ui.PixelIcon

class MainActivity : ComponentActivity() {
    /** A game to open, from a notification tap. The screen picks it up once the view model exists. */
    private var pendingGame by mutableStateOf<Long?>(null)
    private var pendingClip by mutableStateOf<Int?>(null)
    private var pendingFantasy by mutableStateOf(false)
    /** From 128bitPlay's scorebug (bitsports://game?away=…&home=…): the teams to find in today's games. */
    private var pendingTeams by mutableStateOf<List<String>?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AlertNotifier.ensureChannels(applicationContext)
        // The 8-bit sounds load once, off the main thread, so the horn fires on the goal's first frame.
        Sfx.init(applicationContext)
        AlertScheduler.refresh(applicationContext)
        pendingGame = gameFrom(intent)
        pendingClip = clipFrom(intent)
        pendingFantasy = intent?.getBooleanExtra(AlertNotifier.EXTRA_FANTASY, false) == true
        pendingTeams = teamsFrom(intent)
        val store = TeamsStore(applicationContext)
        val prefsStore = PrefsStore(applicationContext)
        setContent {
            val vm: BitsportsViewModel = viewModel(factory = object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    BitsportsViewModel(store, prefsStore, applicationContext) as T
            })
            // From a fantasy alert or the Fantasy Report: the Fantasy tab, and the report if it's waiting.
            LaunchedEffect(pendingFantasy) {
                if (pendingFantasy) {
                    vm.tab = Tab.FANTASY
                    if (com.bit128.bitsports.fantasy.FantasyWatch.pendingReport(applicationContext) != null) vm.showFantasyReport()
                    pendingFantasy = false
                }
            }
            LaunchedEffect(pendingGame) {
                pendingClip?.let { vm.pendingClip = it; pendingClip = null }
                pendingGame?.let { vm.openGame(it); pendingGame = null }
            }
            // Opened from 128bitPlay: once today's games are in, open the one with those teams.
            LaunchedEffect(pendingTeams, vm.gamesLoaded) {
                val names = pendingTeams ?: return@LaunchedEffect
                if (!vm.gamesLoaded) return@LaunchedEffect
                fun has(abbrev: String) = names.any { n -> teamName(abbrev).contains(n, ignoreCase = true) || abbrev.equals(n, ignoreCase = true) }
                val g = vm.games.firstOrNull { has(it.away.abbrev) && has(it.home.abbrev) }
                    ?: vm.games.filter { has(it.away.abbrev) || has(it.home.abbrev) }.singleOrNull()
                g?.let { vm.openGame(it.id) }
                pendingTeams = null
            }
            // Feeds poll only while bitsports is on screen, and refresh the moment it comes back.
            val lifecycle = LocalLifecycleOwner.current.lifecycle
            DisposableEffect(lifecycle) {
                val obs = LifecycleEventObserver { _, e ->
                    when (e) {
                        Lifecycle.Event.ON_START -> vm.onForeground()
                        Lifecycle.Event.ON_STOP -> vm.onBackground()
                        else -> {}
                    }
                }
                lifecycle.addObserver(obs)
                onDispose { lifecycle.removeObserver(obs) }
            }
            val ui = vm.ui
            val density = LocalDensity.current
            val scaled = if (ui.largeText) Density(density.density, density.fontScale * 1.15f) else density
            MaterialTheme(colorScheme = darkColorScheme(background = Ground, surface = Card, primary = Color(ui.accent))) {
                CompositionLocalProvider(LocalUi provides ui, LocalDensity provides scaled) {
                    Surface(color = Ground, modifier = Modifier.fillMaxSize()) {
                        Screens(vm)
                        Box(Modifier.fillMaxSize().statusBarsPadding()) { UpdateBanner(Modifier.align(Alignment.TopCenter)) }
                        PeriodWhistle(vm)
                        vm.finalMoment?.let { f -> FinalMoment(f, onDone = { vm.finalMoment = null }) }
                        vm.fantasyReport?.let { r -> com.bit128.bitsports.ui.FantasyReportMoment(r, onDone = { vm.fantasyReport = null }) }
                        vm.clipReel?.let { r ->
                            BackHandler { vm.clipReel = null }
                            com.bit128.bitsports.ui.ClipPlayer(r, ui.goalStyle, onIndex = { vm.clipReel = r.copy(index = it) }, onClose = { vm.clipReel = null })
                        }
                        vm.goalMoment?.let { g ->
                            GoalMoment(g, ui.goalStyle, ui.goalSound, vm.goalSpecial, vm.goalScoredHome, onDone = { vm.goalMoment = null })
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        gameFrom(intent)?.let { pendingGame = it }
        clipFrom(intent)?.let { pendingClip = it }
        if (intent.getBooleanExtra(AlertNotifier.EXTRA_FANTASY, false)) pendingFantasy = true
        teamsFrom(intent)?.let { pendingTeams = it }
    }

    private fun teamsFrom(intent: Intent?): List<String>? {
        val uri = intent?.data ?: return null
        if ((uri.scheme != "goalpix" && uri.scheme != "bitsports") || uri.host != "game") return null
        return listOfNotNull(uri.getQueryParameter("away"), uri.getQueryParameter("home"))
            .map { it.trim() }.filter { it.length >= 2 }.ifEmpty { null }
    }

    private fun clipFrom(intent: Intent?): Int? = intent?.getIntExtra(AlertNotifier.EXTRA_CLIP, -1)?.takeIf { it > 0 }

    private fun gameFrom(intent: Intent?): Long? =
        intent?.getLongExtra(AlertNotifier.EXTRA_GAME, -1L)?.takeIf { it > 0 }
}

internal fun teamName(abbrev: String) = NhlTeams.byAbbrev(abbrev)?.fullName ?: abbrev

/** How long the LED curtain takes to cover the screen, and to sweep off it again. */
private const val CURTAIN_IN_MS = 220
private const val CURTAIN_OUT_MS = 260
/** A tab switch: a short slide in hard pixel steps. */
private const val TAB_MS = 210

/**
 * The app or a game, with an LED curtain between them: opening a game sweeps a column of lit
 * bulbs across the screen (like the final-horn wipe), swaps what's under it, and sweeps off.
 * Back closes with the same curtain from the other side; on Android 14 the back gesture pulls the
 * curtain in with your thumb (predictive back) and lets go if you change your mind.
 */
@Composable
private fun Screens(vm: BitsportsViewModel) {
    val target = vm.openGameId
    var shown by remember { mutableStateOf(target) }
    // 0 clear, 0..1 covering, 1 covered, 1..2 sweeping off.
    val cover = remember { Animatable(0f) }
    var fromRight by remember { mutableStateOf(false) }
    var closing by remember { mutableStateOf(false) }
    val still = rememberReducedMotion()
    val feel = rememberFeel()
    val scope = rememberCoroutineScope()

    LaunchedEffect(target) {
        if (target == shown) {
            if (!closing && cover.value > 0f && cover.value < 1f) cover.animateTo(0f, tween(120, easing = LinearEasing))
            return@LaunchedEffect
        }
        if (still) { shown = target; cover.snapTo(0f); return@LaunchedEffect }
        if (target != null && !closing) { fromRight = false; feel.tap() }
        if (cover.value > 1f) cover.snapTo(2f - cover.value)
        cover.animateTo(1f, tween((CURTAIN_IN_MS * (1f - cover.value)).toInt(), easing = LinearEasing))
        shown = target
        cover.animateTo(2f, tween(CURTAIN_OUT_MS, easing = LinearEasing))
        cover.snapTo(0f)
    }

    fun close() {
        if (closing) return
        closing = true
        scope.launch {
            try {
                if (!still) {
                    feel.tap()
                    if (cover.value > 1f || cover.value == 0f) { cover.snapTo(0f); fromRight = true }
                    cover.animateTo(1f, tween((CURTAIN_IN_MS * (1f - cover.value)).toInt(), easing = LinearEasing))
                }
                vm.closeGame()
            } finally {
                closing = false
            }
        }
    }

    // Registered before the screens' own back handlers, so a sheet inside the game still closes first.
    PredictiveBackHandler(enabled = shown != null && target != null) { events ->
        try {
            events.collect { e ->
                if (!still) {
                    fromRight = e.swipeEdge == BackEventCompat.EDGE_RIGHT
                    cover.snapTo(e.progress.coerceIn(0f, 1f) * 0.45f)
                }
            }
            close()
        } catch (c: CancellationException) {
            scope.launch { cover.animateTo(0f, tween(120, easing = LinearEasing)) }
            throw c
        }
    }

    Box(Modifier.fillMaxSize()) {
        if (shown != null) GameScreen(vm, onBack = { close() }) else AppShell(vm)
        LedCurtain({ cover.value }, fromRight)
    }
}

/**
 * The curtain itself: a dark LED panel ([cover] 0..1 sweeping on, 1..2 sweeping off) with a
 * leading edge of lit bulbs in the accent colour. It moves a whole column at a time.
 */
@Composable
private fun LedCurtain(cover: () -> Float, fromRight: Boolean) {
    val accent = Color(LocalUi.current.accent)
    val showing by remember { derivedStateOf { cover() > 0f } }
    if (!showing) return
    Canvas(
        Modifier.fillMaxSize().pointerInput(Unit) {
            // Nothing under the curtain takes a tap while it's moving.
            awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } }
        },
    ) {
        val v = cover()
        val cols = 24
        val cell = size.width / cols
        val rows = kotlin.math.ceil(size.height / cell).toInt()
        val span = cols + 2
        val lead = (v.coerceAtMost(1f) * span).toInt().coerceAtMost(cols)
        val tail = ((v - 1f).coerceAtLeast(0f) * span).toInt().coerceAtMost(cols)
        if (lead <= tail) return@Canvas
        val dot = cell * 0.8f
        val inset = (cell - dot) / 2
        val unlit = Color(0xFF161616)
        for (c in tail until lead) {
            val x = (if (fromRight) cols - 1 - c else c) * cell
            drawRect(Color.Black, Offset(x, 0f), Size(cell + 1f, size.height))
            // The two leading columns burn in the accent, the next one at half; the rest are unlit bulbs.
            val edge = if (v < 1f) lead - 1 - c else c - tail
            val color = when {
                v < 1f && edge == 0 -> accent
                v < 1f && edge == 1 -> accent.copy(alpha = 0.55f)
                v >= 1f && edge == 0 -> accent.copy(alpha = 0.55f)
                else -> unlit
            }
            for (r in 0 until rows) {
                drawRoundRect(color, Offset(x + inset, r * cell + inset), Size(dot, dot), CornerRadius(dot * 0.3f))
            }
        }
    }
}

/**
 * The period-end whistle: when one of your teams' games goes to intermission while bitsports is
 * open (Settings → 8-bit sound effects and haptics decide whether you hear or feel it).
 */
@Composable
private fun PeriodWhistle(vm: BitsportsViewModel) {
    val feel = rememberFeel()
    val latest by rememberUpdatedState(feel)
    LaunchedEffect(vm) {
        val seen = HashMap<Long, Boolean>()
        snapshotFlow {
            val mine = vm.followedAbbrevs()
            vm.games.filter { it.away.abbrev in mine || it.home.abbrev in mine }
                .associate { it.id to (it.state.isLive && it.clock?.inIntermission == true) }
        }.collect { now ->
            val whistle = now.any { (id, inter) -> inter && seen[id] == false }
            seen.clear(); seen.putAll(now)
            if (whistle) latest.whistle()
        }
    }
}

/** Home (your teams), Sports (everything you watch), Fantasy, Log (games you've been to) and Settings. */
@Composable
fun AppShell(vm: BitsportsViewModel) {
    if (vm.tab != Tab.HOME) BackHandler { vm.tab = Tab.HOME }
    AskForAlerts(vm)
    val still = rememberReducedMotion()
    Column(Modifier.fillMaxSize()) {
        TopBar(vm)
        AnimatedContent(
            targetState = vm.tab,
            transitionSpec = {
                if (still) {
                    EnterTransition.None togetherWith ExitTransition.None
                } else {
                    // A short pixel slide toward the tab you picked, in hard steps, with a stepped fade.
                    val dir = if (targetState.ordinal > initialState.ordinal) 1 else -1
                    val slide = tween<IntOffset>(TAB_MS, easing = PixelClock.stepped(6))
                    (slideInHorizontally(slide) { w -> dir * w / 4 } + fadeIn(tween(TAB_MS, easing = PixelClock.stepped(3)))) togetherWith
                        (slideOutHorizontally(slide) { w -> -dir * w / 4 } + fadeOut(tween(TAB_MS / 2, easing = PixelClock.stepped(2))))
                }
            },
            modifier = Modifier.weight(1f).fillMaxWidth().clipToBounds(),
            label = "tab",
        ) { tab ->
            Box(Modifier.fillMaxSize()) {
                when (tab) {
                    Tab.HOME -> HomeTab(vm)
                    Tab.SPORTS -> SportsTab(vm)
                    Tab.FANTASY -> FantasyTab(vm)
                    Tab.LOG -> LogTab(vm)
                    Tab.SETTINGS -> SettingsTab(vm)
                }
            }
        }
        NowPlaying()
        BottomNav(vm)
    }
}

/**
 * Android 13+ keeps an app silent until you say yes, so ask as soon as you follow an NHL team
 * (once per launch; Android itself stops asking after two no's, and Home then shows the fix).
 */
@Composable
private fun AskForAlerts(vm: BitsportsViewModel) {
    if (Build.VERSION.SDK_INT < 33) return
    val ctx = LocalContext.current
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { AlertScheduler.refresh(ctx) }
    val following = vm.followedAbbrevs().isNotEmpty()
    var asked by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(following) {
        if (following && !asked && !AlertNotifier.canPost(ctx)) {
            asked = true
            ask.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}

/** Pixelify Sans for the nav labels: rounder than the board type, still pixel. */
private val NavType = FontFamily(Font(R.font.pixelify_sans, FontWeight.Normal))

// The bezel: a 1-pixel highlight on the lit edge and a 1-pixel shadow on the other, like a panel
// on an old console. Local tokens (Theme.kt's are shared).
private val BezelPanel = Color(0xFF080808)
private val BezelLight = Color(0xFF2E2E2E)
private val BezelShade = Color(0xFF000000)

/** A pixel bezel: highlight along the top, a line and shadow along the bottom. */
private fun Modifier.bezel(): Modifier = this.drawBehind {
    val px = 1.dp.toPx().coerceAtLeast(1f)
    drawRect(BezelPanel)
    drawRect(BezelLight, Offset.Zero, Size(size.width, px))
    drawRect(Line, Offset(0f, size.height - 2 * px), Size(size.width, px))
    drawRect(BezelShade, Offset(0f, size.height - px), Size(size.width, px))
}

private const val GOAL_FLASHES = 20

@Composable
fun TopBar(vm: BitsportsViewModel) {
    val accent = Color(LocalUi.current.accent)
    val feel = rememberFeel()
    Row(
        Modifier.fillMaxWidth().height(62.dp).bezel().padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // The lamp keeps flashing for a few seconds after your team's goal.
        var scored by remember { mutableStateOf(false) }
        var rays by remember { mutableStateOf(true) }
        LaunchedEffect(vm.goalMoment) {
            if (vm.goalMoment != null) { scored = true; return@LaunchedEffect }
            if (!scored) return@LaunchedEffect
            scored = false
            try { repeat(GOAL_FLASHES) { rays = !rays; delay(300) } } finally { rays = true }
        }
        GoalLightMark(rays)
        Spacer(Modifier.width(12.dp))
        Text("GOALPIX", color = TextInk, fontFamily = Pixel, fontSize = 16.sp, letterSpacing = 1.sp, modifier = Modifier.weight(1f))
        val live = vm.games.count { it.state.isLive } + vm.espnGames.values.flatten().count { it.isLive }
        if (live > 0) {
            Row(
                Modifier.pixelButton().clickable { feel.tap(); vm.tab = Tab.SPORTS }.padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LiveMarker()
                Spacer(Modifier.width(6.dp))
                Label("$live", color = Live)
            }
        }
    }
}

/** A raised pixel key: highlight top and left, shadow bottom and right. */
private fun Modifier.pixelButton(): Modifier = this.drawBehind {
    val px = 1.dp.toPx().coerceAtLeast(1f)
    drawRect(Card2)
    drawRect(BezelLight, Offset.Zero, Size(size.width, px))
    drawRect(BezelLight, Offset.Zero, Size(px, size.height))
    drawRect(BezelShade, Offset(0f, size.height - px), Size(size.width, px))
    drawRect(BezelShade, Offset(size.width - px, 0f), Size(px, size.height))
}

private val NAV = listOf(Tab.HOME to "icHome", Tab.SPORTS to "icSports", Tab.FANTASY to "icFantasy", Tab.LOG to "icLog", Tab.SETTINGS to "icSettings")

@Composable
private fun BottomNav(vm: BitsportsViewModel) {
    val accent = Color(LocalUi.current.accent)
    val plain = LocalUi.current.plainHeadings
    val feel = rememberFeel()
    val still = rememberReducedMotion()
    val navKit = com.bit128.bitsports.ui.Art.kit(LocalUi.current.accent.toInt(), 0xFFE8ECF4.toInt())
    val index = NAV.indexOfFirst { it.first == vm.tab }.coerceAtLeast(0)
    // The cursor slides between tabs like a menu cursor: in hard steps, not a smooth glide.
    val pos by animateFloatAsState(
        index.toFloat(),
        if (still) snap() else tween(180, easing = PixelClock.stepped(4)),
        label = "cursor",
    )
    BoxWithConstraints(
        Modifier.fillMaxWidth().height(64.dp).drawBehind {
            val px = 1.dp.toPx().coerceAtLeast(1f)
            drawRect(BezelPanel)
            drawRect(Line, Offset.Zero, Size(size.width, px))
            drawRect(BezelLight, Offset(0f, px), Size(size.width, px))
        },
    ) {
        val slot = maxWidth / NAV.size
        // Snapped to a 2dp grid so it lands on whole pixels of the bezel.
        val x = ((slot * pos + (slot - 28.dp) / 2).value / 2).toInt() * 2
        PixelCursor(accent, Modifier.offset(x = x.dp, y = 6.dp))
        Row(Modifier.fillMaxSize()) {
            NAV.forEach { (tab, icon) ->
                val on = vm.tab == tab
                Column(
                    Modifier.weight(1f).fillMaxHeight().clickable {
                        if (vm.tab != tab) feel.tap()
                        vm.tab = tab
                    },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Spacer(Modifier.height(10.dp))
                    com.bit128.bitsports.ui.ArtIcon(listOf(icon), navKit, 24.dp, grey = !on)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        tab.name, color = if (on) TextInk else Muted, fontSize = 12.sp,
                        fontFamily = if (plain) FontFamily.Default else NavType,
                        fontWeight = if (plain) FontWeight.SemiBold else FontWeight.Normal,
                        letterSpacing = if (plain) 0.sp else 1.sp,
                    )
                }
            }
        }
    }
}

/** A blocky cursor, 28 x 6dp: a stepped bar with a dark lip under it. */
@Composable
private fun PixelCursor(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.size(28.dp, 6.dp)) {
        val u = 2.dp.toPx()
        drawRect(color, Offset(u, 0f), Size(size.width - 2 * u, u))
        drawRect(color, Offset(0f, u), Size(size.width, u))
        drawRect(color.copy(alpha = 0.35f), Offset(u, 2 * u), Size(size.width - 2 * u, u))
    }
}

