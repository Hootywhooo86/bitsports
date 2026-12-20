package com.bit128.bitsports.ui

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.bit128.bitsports.LocalUi
import com.bit128.bitsports.R
import com.bit128.bitsports.UiPrefs

/**
 * Game feel: the buzz in your hand and the 8-bit sounds. Everything here honours the viewer's
 * Settings (haptics, goal horn, sound effects, tap sounds) and fails silently: a phone without a
 * vibrator, or a sound that hasn't loaded yet, just stays quiet.
 */
object Haptics {
    /** The goal horn in your hand: long, short, short, long. Timings in ms, off/on alternating. */
    val GOAL_TIMINGS = longArrayOf(0, 420, 110, 110, 90, 110, 110, 520)
    val GOAL_AMPLITUDES = intArrayOf(0, 255, 0, 190, 0, 190, 0, 255)

    /** The same shape for a notification channel (which takes timings only). */
    val GOAL_PATTERN = GOAL_TIMINGS

    private fun vibrator(context: Context): Vibrator? = runCatching {
        if (Build.VERSION.SDK_INT >= 31) {
            context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }.getOrNull()?.takeIf { it.hasVibrator() }

    fun goal(context: Context) {
        val v = vibrator(context) ?: return
        runCatching {
            val effect = if (v.hasAmplitudeControl()) VibrationEffect.createWaveform(GOAL_TIMINGS, GOAL_AMPLITUDES, -1)
            else VibrationEffect.createWaveform(GOAL_TIMINGS, -1)
            v.vibrate(effect)
        }
    }

    /** A light tick, for tab taps and primary buttons. */
    fun tick(context: Context) {
        val v = vibrator(context) ?: return
        runCatching {
            val effect = when {
                Build.VERSION.SDK_INT >= 29 -> VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK)
                v.hasAmplitudeControl() -> VibrationEffect.createOneShot(12, 70)
                else -> VibrationEffect.createOneShot(10, VibrationEffect.DEFAULT_AMPLITUDE)
            }
            v.vibrate(effect)
        }
    }

    /** A firmer double tap: the final buzzer, a period ending. */
    fun thud(context: Context) {
        val v = vibrator(context) ?: return
        runCatching {
            val t = longArrayOf(0, 60, 80, 140)
            val effect = if (v.hasAmplitudeControl()) VibrationEffect.createWaveform(t, intArrayOf(0, 160, 0, 220), -1)
            else VibrationEffect.createWaveform(t, -1)
            v.vibrate(effect)
        }
    }
}

/**
 * The 8-bit sounds, loaded once into a [SoundPool] (decoded off the main thread by the pool) so
 * they play instantly. [init] is cheap to call again.
 */
object Sfx {
    enum class Sound(val res: Int, val volume: Float) {
        HORN(R.raw.goal_horn, 1f),
        WHISTLE(R.raw.whistle_period, 0.8f),
        BUZZER(R.raw.buzzer_final, 0.8f),
        CRACK(R.raw.stick_crack, 0.7f),
        TINK(R.raw.puck_tink, 0.35f),
    }

    private var pool: SoundPool? = null
    private val ids = HashMap<Sound, Int>()
    private val loaded = HashSet<Int>()

    @Synchronized
    fun init(context: Context) {
        if (pool != null) return
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        val p = runCatching { SoundPool.Builder().setMaxStreams(4).setAudioAttributes(attrs).build() }.getOrNull() ?: return
        p.setOnLoadCompleteListener { _, id, status -> if (status == 0) synchronized(this) { loaded += id } }
        val app = context.applicationContext
        Sound.entries.forEach { s -> runCatching { ids[s] = p.load(app, s.res, 1) } }
        pool = p
    }

    /** Plays [s] if it has loaded; returns a stream id for [stop], or 0. */
    @Synchronized
    fun play(s: Sound): Int {
        val p = pool ?: return 0
        val id = ids[s]?.takeIf { it in loaded } ?: return 0
        return runCatching { p.play(id, s.volume, s.volume, 1, 0, 1f) }.getOrDefault(0)
    }

    @Synchronized
    fun stop(stream: Int) {
        if (stream != 0) runCatching { pool?.stop(stream) }
    }
}

/**
 * Feel for a screen: one place that knows the viewer's settings. Get it with [rememberFeel].
 */
@Stable
class Feel(private val context: Context, private val prefs: UiPrefs) {
    /** Tab taps and primary buttons: a light tick, and the puck tink if tap sounds are on. */
    fun tap() {
        if (prefs.haptics) Haptics.tick(context)
        if (prefs.tapSounds) Sfx.play(Sfx.Sound.TINK)
    }

    /** The goal: the horn (if the goal horn is on) and the long-short-short-long buzz. Returns the horn's stream. */
    fun goal(sound: Boolean = prefs.goalSound): Int {
        if (prefs.haptics) Haptics.goal(context)
        return if (sound) Sfx.play(Sfx.Sound.HORN) else 0
    }

    fun whistle() {
        if (prefs.haptics) Haptics.thud(context)
        if (prefs.soundEffects) Sfx.play(Sfx.Sound.WHISTLE)
    }

    fun buzzer() {
        if (prefs.haptics) Haptics.thud(context)
        if (prefs.soundEffects) Sfx.play(Sfx.Sound.BUZZER)
    }

    /** The slapshot leaving the stick on pull-to-refresh. */
    fun crack() {
        if (prefs.haptics) Haptics.tick(context)
        if (prefs.soundEffects) Sfx.play(Sfx.Sound.CRACK)
    }
}

@Composable
fun rememberFeel(): Feel {
    val context = LocalContext.current
    val prefs = LocalUi.current
    return remember(context, prefs) { Sfx.init(context); Feel(context, prefs) }
}
