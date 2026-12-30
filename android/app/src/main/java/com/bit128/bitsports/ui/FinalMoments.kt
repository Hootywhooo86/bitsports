package com.bit128.bitsports.ui

import com.bit128.bitsports.nhl.Game
import com.bit128.bitsports.nhl.GameDetail
import kotlin.math.sin

/**
 * The final horn, as a 128 x 128 moment in acts. The top 60 rows are the building, the winners
 * celebrating in it; the score and names sit on the dark board underneath.
 *
 *   wipe     the winner's colours sweep across, then pull away to show the final score, the
 *            loser's number dimmed to grey
 *   stars    the three stars spin in from the right, one at a time, and sparkle as they land
 *            beside each name
 *   shutout  (if there was one) the lights drop and the goalie raises his arms in the spotlight
 *   cup      (if this won the Stanley Cup) the trophy rises through falling confetti
 *
 * Pure, so every frame is tested for spacing like the rest of the boards.
 */
object FinalMoments {
    const val COLS = 128
    const val ROWS = 128
    /** Where the picture ends and the board begins. */
    const val ART = 60
    private const val WIPE = 14
    private const val STAR_EACH = 8
    private const val SHUTOUT = 16
    private const val CUP = 24

    data class Info(
        val game: Game,
        val stars: List<String>,
        /** The winning goalie's name when the loser didn't score. */
        val shutoutGoalie: String? = null,
        val shutout: Boolean = false,
        val cup: Boolean = false,
        val tag: String = "FINAL",
    )

    fun info(d: GameDetail, cup: Boolean = false): Info {
        val g = d.game
        val a = g.away.score ?: 0
        val h = g.home.score ?: 0
        val ot = g.clock?.periodType == "OT" || (g.clock?.period ?: 0) > 3
        val so = g.clock?.periodType == "SO" || d.plays.any { it.periodType == "SO" }
        return Info(g, d.threeStars, shutoutGoalie(d), shutout = minOf(a, h) == 0 && a != h, cup = cup,
            tag = if (so) "FINAL/SO" else if (ot) "FINAL/OT" else "FINAL")
    }

    /** The goalie who faced every shot the losing side took, when they never scored. Shared shutouts get no name. */
    fun shutoutGoalie(d: GameDetail): String? {
        val g = d.game
        val a = g.away.score ?: 0
        val h = g.home.score ?: 0
        if (minOf(a, h) != 0 || a == h) return null
        val loserId = if (a == 0) g.away.id else g.home.id
        val goalies = d.plays.filter { it.teamId == loserId && it.type in setOf("shot-on-goal", "missed-shot") && it.details.has("goalieInNetId") }
            .map { it.details.optInt("goalieInNetId") }.toSet()
        return goalies.singleOrNull()?.let { d.roster[it] }
    }

    fun frames(i: Info): Int = WIPE + STAR_EACH * i.stars.size.coerceAtMost(3) + 6 + (if (i.shutout) SHUTOUT else 0) + (if (i.cup) CUP else 0)

    fun build(i: Info, frame: Int): LedGrid {
        val g = LedGrid(COLS, ROWS)
        val f = frame.coerceAtLeast(0)
        val starsEnd = WIPE + STAR_EACH * i.stars.size.coerceAtMost(3) + 6
        val shutEnd = starsEnd + if (i.shutout) SHUTOUT else 0
        when {
            i.cup && f >= shutEnd -> cup(g, i, f - shutEnd)
            i.shutout && f >= starsEnd -> { result(g, i, f, lit = false); shutout(g, i, f - starsEnd) }
            f < WIPE -> wipe(g, i, f)
            else -> { result(g, i, f); stars(g, i, f - WIPE) }
        }
        return g
    }

    private fun winner(i: Info) = if ((i.game.away.score ?: 0) >= (i.game.home.score ?: 0)) i.game.away.abbrev else i.game.home.abbrev

    /** The winners in their building, FINAL, then the score with the loser dimmed and the codes in team colour. */
    private fun result(g: LedGrid, i: Info, f: Int, lit: Boolean = true) {
        val a = i.game.away.score ?: 0
        val h = i.game.home.score ?: 0
        val (ai, hi) = TeamInk.pair(i.game.away.abbrev, i.game.home.abbrev)
        val ink = if (a >= h) ai else hi
        if (lit) {
            val kit = Art.kitOf(winner(i), ink)
            Art.draw(g, "rinkroar", f / 2, 0, -4, kit, bottom = ART)
            confetti(g, f, 34, listOf(kit.main, HockeyBoard.WHITE, PixelArt.GOLD), ART)
            val hop = intArrayOf(0, 1, 2, 3, 4, 5)
            for ((k, x) in listOf(-8, 78).withIndex()) {
                val p = hop[(f / 2 + k * 3) % 6]
                Art.draw(g, "mjump", p, x, 1 - if (p in 2..4) 3 else 0, kit, flip = k == 1, bottom = ART)
            }
            Art.draw(g, "mwin", f / 3, 34, 1, kit, bottom = ART)
        }
        g.fill(0, ART, COLS, 1, ink)
        g.textCenter(i.tag, 64, HockeyBoard.WHITE)
        val step = (PixelFont.W + 1) * 3
        val all = "$a-$h"
        val x0 = (COLS - PixelFont.width(all, 3)) / 2
        g.text("$a", x0, 75, if (a >= h) ai else HockeyBoard.DIM, 3)
        g.text("-", x0 + "$a".length * step, 75, HockeyBoard.DIM, 3)
        g.text("$h", x0 + ("$a".length + 1) * step, 75, if (h >= a) hi else HockeyBoard.DIM, 3)
        g.text(i.game.away.abbrev, 4, 78, ai)
        g.textRight(i.game.home.abbrev, COLS - 5, 78, hi)
    }

    private fun confetti(g: LedGrid, f: Int, n: Int, colors: List<Int>, bottom: Int) {
        g.shape()
        for (k in 0 until n) {
            val y = ((PixelArt.rand(k * 3 + 1) * bottom).toInt() + f * (1 + k % 3)) % bottom
            val x = Math.floorMod((PixelArt.rand(k * 3) * COLS).toInt() + (sin((f + k) * .5) * 2).toInt(), COLS)
            val c = colors[k % colors.size]
            // Paper turning over as it falls: flat, on edge, and in shade.
            when ((f + k) % 4) { 0 -> { g.put(x, y, c); if (x + 1 < COLS) g.put(x + 1, y, c) }; 1 -> g.put(x, y, c); 2 -> { g.put(x, y, c); if (y + 1 < bottom) g.put(x, y + 1, c) }; else -> g.put(x, y, Art.mix(c, 0xFF101024.toInt(), .45f)) }
        }
    }

    /** The winner's stripes sweep in from the left, then pull off to the right, uncovering the score. */
    private fun wipe(g: LedGrid, i: Info, f: Int) {
        val kit = Art.kitOf(winner(i))
        val main = Art.ramp(kit.main); val trim = Art.ramp(if (kit.trim == 0xFF000000.toInt()) HockeyBoard.DIM else kit.trim)
        val inEdge = if (f < 7) (f + 1) * 20 else COLS
        val outEdge = if (f < 7) 0 else (f - 6) * 20
        if (f >= 7) {
            result(g, i, f)
            // Keep two dark columns between what's uncovered and the curtain.
            g.fill(outEdge - 2, 0, 2, ROWS, 0)
        }
        g.shape()
        // Heavy cloth: each stripe is lit across its folds.
        for (y in 0 until ROWS) for (x in outEdge until inEdge.coerceAtMost(COLS)) {
            val s = Math.floorMod(x + y / 2, 36)
            val fold = 3.6f + 1.7f * sin(x * .32 + y * .03 + f * .6).toFloat()
            val r = if (s < 20) main else trim
            g.put(x, y, if (s == 20 || s == 35) 0xFFE8ECF4.toInt() else r[(fold + Art.steps(.1f, x, y) * 2.5f).toInt().coerceIn(1, 6)])
        }
    }

    /** Three stars spin in along their rows and sparkle where they land, then the names light. */
    private fun stars(g: LedGrid, i: Info, f: Int) {
        i.stars.take(3).forEachIndexed { k, name ->
            val y = 99 + k * 10
            val age = f - k * STAR_EACH
            if (age < 0) return@forEachIndexed
            val landX = 4
            val x = if (age < 6) COLS - (age + 1) * ((COLS - landX) / 6) else landX
            // The tail: gold fading to dark behind it while it flies.
            if (age < 6) {
                g.shape()
                for (t in 1..30) {
                    val c = Art.mix(PixelArt.GOLD, 0xFF000000.toInt(), t / 30f)
                    g.put(x + 9 + t, y + 4, c)
                    if (t % 2 == 0) g.put(x + 9 + t, y + 3 + (t / 2 % 2) * 2, c)
                }
            }
            Art.draw(g, "sstar", if (age < 6) age else 0, x - 1, y - 2, Art.visitors)
            if (age in 6..9) {
                g.shape()
                for ((dx, dy) in listOf(-3 to 0, 11 to 0, -2 to 8, 11 to 8)) g.put(landX + dx, y + dy, HockeyBoard.WHITE)
            }
            if (age >= 6) {
                val n = PixelFont.clean(name.substringAfterLast(' ')).take(PixelFont.fits(COLS - 22))
                g.text(n, 20, y, if (k == 0) HockeyBoard.WHITE else HockeyBoard.MUTED)
            }
        }
    }

    /** The house goes dark, the spotlights find the goalie, and his arms go up. */
    private fun shutout(g: LedGrid, i: Info, f: Int) {
        val kit = Art.kitOf(winner(i))
        Art.draw(g, "rinkroar", f / 2, 0, -4, kit, bottom = ART)
        Art.shade(g, (f * .2f).coerceAtMost(.72f), ART)
        val swing = (8 - f).coerceAtLeast(0) * .09
        Art.beam(g, 4, -6, Math.toRadians(46.0) + swing, .16, 110, 0xFFFFF2C8.toInt(), .75f, ART)
        Art.beam(g, 124, -6, Math.toRadians(134.0) - swing, .16, 110, 0xFFCFE4FF.toInt(), .75f, ART)
        if (f < 4) Art.draw(g, "mgoalie", 0, 34, 11, kit, bottom = ART) else Art.draw(g, "mwin", f / 3, 34, 1 - if (f in 4..6) 2 else 0, kit, bottom = ART)
        if (f >= 7) {
            val drop = intArrayOf(-30, -10, 3, 0)[(f - 7).coerceAtMost(3)]
            Art.draw(g, "TSO", 0, 1, ART - 31 + drop, kit, bottom = ART, shine = (f - 10) * 14)
        }
        val who = i.shutoutGoalie?.let { PixelFont.clean(it.substringAfterLast(' ')) } ?: PixelFont.clean(com.bit128.bitsports.alerts.AlertCopy.nick(winner(i)))
        val scale = if (PixelFont.width(who, 2) <= COLS - 6) 2 else 1
        if (f >= 8) g.textCenter(who.take(PixelFont.fits(COLS - 6, scale)), if (scale == 2) 105 else 108, TeamInk.of(winner(i)), scale)
    }

    private val GLINTS = listOf(40 to 14, 82 to 22, 52 to 60, 76 to 78)

    /** The trophy rises into the beams through falling confetti, over a roaring house. */
    private fun cup(g: LedGrid, i: Info, f: Int) {
        val kit = Art.kitOf(winner(i))
        val floor = 112
        Art.draw(g, "roar", f / 2, 0, 0, kit, bottom = floor)
        Art.shade(g, .6f, floor)
        for (k in 0..4) Art.beam(g, 64, 118, Math.toRadians(-90.0 + (k - 2) * 27 + 6 * sin(f * .35 + k)), .10, 150, if (k % 2 == 0) 0xFFFFE9A8.toInt() else Art.mix(kit.main, -1, .4f), .8f, floor)
        Art.light(g, 0xFFFFF2C8.toInt(), 0, 0, COLS, floor) { x, y -> .5f - kotlin.math.hypot(x - 64f, y - 48f) / 110f }
        confetti(g, f, 60, listOf(kit.main, PixelArt.GOLD, HockeyBoard.WHITE, kit.main), floor)
        val top = (floor - f * 12).coerceAtLeast(3)
        Art.draw(g, "cup", 0, 28, top, kit, bottom = floor)
        // The silver catches the light.
        if (f > 9) for ((k, spot) in GLINTS.withIndex()) if ((f + k * 2) % 5 == 0) {
            val (x, y) = spot
            g.shape()
            for (d in -2..2) { g.put(x + d, y, HockeyBoard.WHITE); g.put(x, y + d, HockeyBoard.WHITE) }
        }
        if (f >= 11) {
            val drop = intArrayOf(-34, -12, 3, 0)[(f - 11).coerceAtMost(3)]
            Art.draw(g, "TCUP", 0, 1, floor - 31 + drop, kit, bottom = floor, shine = (f - 14) * 12)
        }
        g.fill(0, floor, COLS, ROWS - floor, 0)
        g.fill(0, floor, COLS, 1, PixelArt.GOLD)
        g.textCenter("STANLEY CUP!", 117, PixelArt.GOLD)
    }

    /** One frame each for the notification (128 x 44): the goalie or the trophy, beside the words. */
    fun badges(i: Info): List<LedGrid> = listOfNotNull(
        if (i.shutout) LedGrid(COLS, HockeyBoard.ROWS).apply {
            Art.draw(this, "mwin", 1, -16, -13, Art.kitOf(winner(i)))
            text("SHUTOUT", 34, 10, HockeyBoard.WARN, 2)
            val who = i.shutoutGoalie?.let { PixelFont.clean(it.substringAfterLast(' ')) } ?: PixelFont.clean(com.bit128.bitsports.alerts.AlertCopy.nick(winner(i)))
            text(who.take(PixelFont.fits(COLS - 36)), 34, 28, TeamInk.of(winner(i)))
        } else null,
        if (i.cup) LedGrid(COLS, HockeyBoard.ROWS).apply {
            Art.draw(this, "mcup", 0, 0, 2, Art.kitOf(winner(i)))
            text("STANLEY", 36, 8, PixelArt.GOLD, 2)
            text("CUP!", 36, 26, TeamInk.of(winner(i)), 2)
        } else null,
    )
}
