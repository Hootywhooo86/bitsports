package com.bit128.bitsports.ui

import com.bit128.bitsports.alerts.AlertCopy
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin

/**
 * The full-screen GOAL moment: a 128 x 128 picture, one frame per ~120 ms. The top 96 rows are
 * the building (crowd, glass, ice) with something happening in it; the team and scorer sit on a
 * dark band along the bottom, where nothing crosses them.
 *
 *   lamp   the goal light spins, sweeping its beams over the crowd
 *   burst  the scorer leaps at the glass, the team's colours bursting out behind
 *   puck   a slapshot, and the puck comes straight at you and cracks the glass
 *   text   just the words, blinking between white and the team colour
 *   shockwave  the old score shakes, bursts into pixels that rain down and settle as the new one
 *   celly  the scorer flies in, drops to one knee and slides through his own spray
 *   ripple the puck beats the goalie high and the twine bulges and wobbles
 *
 * Special goals take over whichever style you picked: hats pile up on a hat trick, a one-timer
 * under the sirens on a power play, the goalie races for the bench on an empty-netter, and
 * fireworks go up for a career milestone.
 */
object GoalMoments {
    const val COLS = 128
    const val ROWS = 128
    /** Where the picture ends and the names begin. */
    const val ART = 96
    /** Frames in one run of the moment (~3.2 s); previews loop them. */
    const val FRAMES = 27

    private const val WHITE = 0xFFFFFFFF.toInt()
    private const val LAMP = 0xFFFF5060.toInt()
    private const val FROST = 0xFFDFF3FF.toInt()
    /** Where a full-size figure's skates touch the ice, in his own frame and in the picture. */
    private const val FEET = 106
    private const val ICE = 94

    val STYLES = listOf("lamp", "burst", "puck", "text", "shockwave", "celly", "ripple")

    /**
     * [scorer] and [total] fill the bottom line; null scorer (a settings preview) shows just the
     * team. [before]/[after] are the score lines ("2-1") the shockwave blows up and rebuilds.
     */
    fun build(
        style: String, teamAbbrev: String, scorer: String?, total: Int?, frame: Int,
        special: GoalSpecial? = null, before: String? = null, after: String? = null,
    ): LedGrid {
        val g = LedGrid(COLS, ROWS)
        val led = TeamInk.of(teamAbbrev)
        val f = frame.coerceAtLeast(0)
        val words = special == null && style == "text"
        if (words) g.textCenter("GOAL!", 40, if (f % 4 < 2) HockeyBoard.WHITE else led, 4)
        else {
            val kit = Art.kitOf(teamAbbrev)
            when (special) {
                is GoalSpecial.HatTrick -> hatTrick(g, kit, f, special.goals)
                is GoalSpecial.PowerPlay -> powerPlay(g, kit, f)
                is GoalSpecial.EmptyNet -> emptyNet(g, kit, f)
                is GoalSpecial.Milestone -> milestone(g, kit, f, special.label)
                null -> when (style) {
                    "burst" -> burst(g, kit, f)
                    "puck" -> puck(g, kit, f)
                    "shockwave" -> shockwave(g, kit, f, before ?: "1-1", after ?: "2-1")
                    "celly" -> celly(g, kit, f)
                    "ripple" -> ripple(g, kit, f)
                    else -> lamp(g, kit, f)
                }
            }
            g.fill(0, ART, COLS, ROWS - ART, 0)
            g.fill(0, ART, COLS, 1, led)
            g.fill(0, ART + 1, COLS, 1, Art.mix(0xFF000000.toInt(), led, .45f))
        }
        val nick = PixelFont.clean(AlertCopy.nick(teamAbbrev))
        val scale = if (PixelFont.width(nick, 2) <= COLS - 4) 2 else 1
        g.textCenter(nick.take(PixelFont.fits(COLS, scale)), if (scale == 2) 101 else 105, led, scale)
        if (scorer != null) {
            val line = PixelFont.clean(scorer.substringAfterLast(' ')) + (total?.let { " ($it)" } ?: "")
            g.textCenter(line.take(PixelFont.fits(COLS)), 119, HockeyBoard.WHITE)
        }
        return g
    }

    // ---------- pieces ----------

    private fun bowl(g: LedGrid, kit: Art.Kit, f: Int, dim: Float = 0f, roar: Boolean = true) {
        Art.draw(g, if (roar) "roar" else "bowl", f / 2, 0, ART - 112, kit, bottom = ART)
        Art.shade(g, dim, ART)
        flashes(g, f, 4)
    }

    /** Camera flashes: a few pops a frame up in the seats. */
    private fun flashes(g: LedGrid, f: Int, n: Int) {
        g.shape()
        for (k in 0 until n) {
            val x = (PixelArt.rand(f * 31 + k * 7) * COLS).toInt(); val y = 6 + (PixelArt.rand(f * 17 + k * 13) * 46).toInt()
            g.put(x, y, WHITE)
            for ((dx, dy) in CROSS) g.put(x + dx, y + dy, 0xFFBFD8FF.toInt())
        }
    }
    private val CROSS = listOf(-1 to 0, 1 to 0, 0 to -1, 0 to 1)
    private val DROP = intArrayOf(-44, -18, 4, -2, 0)

    /** The lettering slams down from the rafters on frame [at], bounces once, and a glint crosses it. */
    private fun title(g: LedGrid, name: String, f: Int, at: Int, kit: Art.Kit, y: Int = ART - 1 - Art.height(name)) {
        val k = f - at
        if (k < 0) return
        if (k == 2) Art.light(g, WHITE, 0, y, COLS, ART) { _, yy -> .5f * (yy - y) / (ART - y) }
        Art.draw(g, name, 0, 1, y + DROP[k.coerceAtMost(DROP.size - 1)], kit, bottom = ART, shine = if (k > 4) (k - 5) * 14 - 8 else null)
        if (k in 2..5) {
            g.shape()
            for (i in 0 until 18) {
                val side = if (i % 2 == 0) -1 else 1
                g.put(64 + side * (30 + (PixelArt.rand(i * 5) * 30).toInt() + (k - 2) * 5), ART - 2 - (PixelArt.rand(i * 5 + 1) * 10).toInt() - (k - 2) * 2, FROST)
            }
        }
    }

    /** Ice thrown up off a blade at ([x], [y]), blown to the left. */
    private fun spray(g: LedGrid, x: Int, y: Int, f: Int, n: Int = 46, reach: Int = 34) {
        g.shape()
        for (i in 0 until n) {
            val t = PixelArt.rand(i * 3 + f * 101); val h = PixelArt.rand(i * 3 + 1 + f * 57)
            val px = x - (t * reach).toInt(); val py = y - (h * (4 + 18 * t * (1.3f - t))).toInt()
            if (py < ART) g.put(px, py, if (h > .6f) FROST else if (i % 3 == 0) 0xFF9CC8E6.toInt() else WHITE)
        }
    }

    private fun shadow(g: LedGrid, cx: Int, half: Int, y: Int = ICE) =
        Art.light(g, 0xFF1B2B52.toInt(), cx - half, y - 3, cx + half, y + 3) { x, yy ->
            val dx = (x - cx).toFloat() / half; val dy = (yy - y) / 3f; if (dx * dx + dy * dy < 1f) .6f else 0f
        }

    /** A full-size figure standing on the ice; frames of figures 128 tall have their skates at 118. */
    private fun hero(g: LedGrid, name: String, frame: Int, x: Int, kit: Art.Kit, flip: Boolean = false) =
        Art.draw(g, name, frame, x, ICE - (if (Art.height(name) == 128) 118 else FEET), kit, flip, bottom = ART)

    // ---------- styles ----------

    private fun lamp(g: LedGrid, kit: Art.Kit, f: Int) {
        bowl(g, kit, f, dim = .5f)
        val a = 2 * Math.PI * f / 8
        // The mirror turns toward us at a quarter turn; the beams swing with it, flattened by our view.
        for (k in 0..1) {
            val t = a + k * Math.PI
            Art.beam(g, 64, 34, kotlin.math.atan2(sin(t) * .45, cos(t)), .30, 120, LAMP, .95f, ART)
        }
        Art.light(g, 0xFFFF2030.toInt(), 0, 0, COLS, ART) { x, y -> .42f - hypot((x - 64f), (y - 34f)) / 120f }
        Art.draw(g, "lamp", f, 28, 3, kit, bottom = ART)
        title(g, "TGOAL", f, 5, kit)
    }

    private fun rays(g: LedGrid, kit: Art.Kit, f: Int, cx: Int, cy: Int) {
        val light = Art.mix(kit.main, WHITE, .25f); val dark = Art.mix(0xFF0A0A1C.toInt(), kit.trim, .55f)
        g.shape()
        for (y in 0 until ART) for (x in 0 until COLS) {
            val d = hypot((x - cx).toFloat(), (y - cy).toFloat())
            val t = Math.floorMod(((kotlin.math.atan2((y - cy).toDouble(), (x - cx).toDouble()) / Math.PI * 9 + f * .16) * 1000).toInt(), 2000)
            val c = if (t < 1000) light else dark
            val edge = (d / 95f).coerceIn(0f, 1f)
            g.put(x, y, Art.mix(c, 0xFF05060F.toInt(), Art.steps(edge * edge * .95f, x, y)))
        }
        Art.light(g, 0xFFFFF4D0.toInt(), 0, 0, COLS, ART) { x, y -> .75f - hypot((x - cx).toFloat(), (y - cy).toFloat()) / 52f }
    }

    private fun burst(g: LedGrid, kit: Art.Kit, f: Int) {
        rays(g, kit, f, 64, 40)
        // Confetti blown out from behind him.
        g.shape()
        for (i in 0 until 70) {
            val a = PixelArt.rand(i * 4) * 6.283f; val v = 2f + PixelArt.rand(i * 4 + 1) * 5f; val t = (f + PixelArt.rand(i * 4 + 2) * 12) % 18
            val x = 64 + (cos(a.toDouble()) * v * t).toInt(); val y = 44 + (sin(a.toDouble()) * v * t * .7 + t * t * .1).toInt()
            if (y < ART - 1) { val c = listOf(kit.main, WHITE, kit.trim, PixelArt.GOLD)[i % 4]; g.put(x, y, c); if ((f + i) % 3 != 0) g.put(x + 1, y, c) }
        }
        val pose = intArrayOf(0, 0, 1, 2, 3, 3, 4, 5, 0, 1, 2, 3, 3, 3)
        // The camera tilts down with him as the word lands, so his face stays in the picture.
        val top = intArrayOf(-20, -20, -21, -21, -18, -14, -10, -8, -6, -6, -5, -3, -1, 0)
        val k = f.coerceAtMost(pose.size - 1)
        Art.draw(g, "jump", pose[k], 0, top[k], kit, bottom = ART)
        title(g, "TGOAL", f, 11, kit)
    }

    private fun puck(g: LedGrid, kit: Art.Kit, f: Int) {
        bowl(g, kit, f, roar = f >= 14)
        if (f < 16) {
            val pose = intArrayOf(0, 1, 2, 3, 3, 4, 5, 6, 7)[f.coerceAtMost(8)]
            shadow(g, 40, 34)
            hero(g, "slap", pose, -22, kit)
            if (f in 5..7) spray(g, 44 + (f - 5) * 6, ICE, f, 30, 20)
            if (f < 6) Art.draw(g, "puck", 7, 38, ICE - 17, kit, bottom = ART)
        }
        // Off the blade, spinning, straight at the camera.
        if (f in 7..12) {
            val k = f - 7
            val x = 66 + k * 1; val y = 62 - k * 5
            Art.draw(g, "puckfly", k, x - 24, y - 24, kit, bottom = ART)
            g.shape()
            for (i in 1..6) g.put(x - 4 - i * (2 + k / 2), y + 4 + i * 3, if (i % 2 == 0) FROST else 0xFF9CC8E6.toInt())
        }
        if (f >= 13) {
            // It hits the glass in front of us: a white star, then cracks that stay.
            val age = f - 13
            if (age < 2) Art.light(g, WHITE, 0, 0, COLS, ART) { x, y -> (if (age == 0) 1.1f else .6f) - hypot(x - 72f, y - 34f) / 90f }
            cracks(g, 72, 34, (age + 1) * 22)
            if (age < 9) Art.draw(g, "puck", 2 + age, 59, 21 + age * age, kit, bottom = ART)
        }
        title(g, "TGOAL", f, 15, kit)
    }

    private fun cracks(g: LedGrid, cx: Int, cy: Int, reach: Int) {
        g.shape()
        for (k in 0 until 13) {
            var a = k * 6.283 / 13 + PixelArt.rand(k) * .3; var x = cx.toDouble(); var y = cy.toDouble()
            val len = (30 + PixelArt.rand(k + 40) * 62).coerceAtMost(reach.toFloat()).toInt()
            for (i in 0 until len) {
                if (i % 9 == 8) a += (PixelArt.rand(k * 100 + i) - .5) * .8
                x += cos(a); y += sin(a)
                if (y >= ART) break
                if (i > 3) { g.put(x.toInt(), y.toInt(), if (i % 5 == 0) FROST else WHITE); if (i < len / 2) g.put(x.toInt() + 1, y.toInt() + 1, 0xFF6C8CB4.toInt()) }
            }
        }
        for (r in listOf(11, 24)) if (r < reach) for (i in 0 until r * 5) {
            val a = i * 6.283 / (r * 5)
            if (PixelArt.rand(r * 50 + i / 6) < .6f) { val y = cy + (sin(a) * (r + (i / 6) % 3)).toInt(); if (y < ART) g.put(cx + (cos(a) * (r + (i / 6) % 3)).toInt(), y, 0xFFC8E2F6.toInt()) }
        }
    }

    private fun shockwave(g: LedGrid, kit: Art.Kit, f: Int, before: String, after: String) {
        val scale = if (PixelFont.width(before, 4) <= 116 && PixelFont.width(after, 4) <= 116) 4 else 3
        val y = 30
        val colors = listOf(kit.main, Art.mix(kit.main, WHITE, .5f), WHITE, PixelArt.GOLD)
        fun x(s: String) = (COLS - PixelFont.width(s, scale)) / 2
        bowl(g, kit, f, dim = if (f < 16) .62f else .35f, roar = f >= 6)
        when {
            // The old score, shaking harder and harder, heat building behind it.
            f < 6 -> {
                Art.light(g, kit.main, 0, 0, COLS, ART) { px, py -> f * .13f - hypot(px - 64f, (py - 44f) * 1.4f) / 130f }
                val shake = if (f % 2 == 0) f / 2 else -(f / 2)
                Art.big(g, before, x(before) + shake, y + if (f > 3) (f % 3) - 1 else 0, scale, Art.visitors)
            }
            // It bursts: a ring races out, every pixel flies, then gravity takes them.
            f < 16 -> {
                val t = (f - 6).toFloat()
                ring(g, 64, 44, t * 13 + 6, 9f, kit)
                if (f == 6) Art.light(g, WHITE, 0, 0, COLS, ART) { px, py -> 1.1f - hypot(px - 64f, py - 44f) / 70f }
                g.shape()
                PixelArt.textCells(before, x(before), y, scale).forEachIndexed { i, (cx, cy) ->
                    val vx = (PixelArt.rand(i * 3) - 0.5f) * 11f
                    val vy = -PixelArt.rand(i * 3 + 1) * 8f - 1f
                    val py = cy + vy * t + 0.7f * t * t
                    if (py < ART - 2) g.put((cx + vx * t).toInt(), py.toInt(), colors[i % colors.size])
                }
            }
            // The rain gathers back up into the new score.
            f < 21 -> {
                val t = (f - 16) / 4.5f
                val e = 1f - (1f - t).let { it * it }
                g.shape()
                PixelArt.textCells(after, x(after), y, scale).forEachIndexed { i, (tx, ty) ->
                    val sx = PixelArt.rand(i * 5 + 2) * COLS
                    g.put((sx + (tx - sx) * e).toInt(), (ART - 3 + (ty - ART + 3) * e).toInt(), colors[i % colors.size])
                }
            }
            else -> {
                ring(g, 64, 44, (f - 20) * 15f, 7f, kit)
                Art.big(g, after, x(after), y, scale, kit)
                Art.draw(g, "tGOAL", 0, 20, ART - 29, kit, bottom = ART)
            }
        }
    }

    private fun ring(g: LedGrid, cx: Int, cy: Int, r: Float, w: Float, kit: Art.Kit) =
        Art.light(g, Art.mix(kit.main, WHITE, .4f), 0, 0, COLS, ART) { x, y ->
            val d = kotlin.math.abs(hypot((x - cx).toFloat(), (y - cy) * 1.5f) - r) / w
            if (d < 1f) (1f - d) * (1.1f - r / 170f) else 0f
        }

    private fun celly(g: LedGrid, kit: Art.Kit, f: Int) {
        bowl(g, kit, f)
        when {
            // Flying in, a full stride a second.
            f < 9 -> {
                val x = -104 + f * 12
                shadow(g, x + 60, 30)
                hero(g, "skate", f, x, kit)
                spray(g, x + 40, ICE, f, 16, 16)
            }
            // Down on one knee, sliding to a stop through his own spray, and he stays there.
            else -> {
                val k = f - 9
                val x = 8 - 30 / (k + 1)
                shadow(g, x + 62, 40)
                hero(g, "slide", if (k < 3) 0 else if ((k / 4) % 2 == 0) 1 else 2, x, kit)
                if (k < 9) spray(g, x + 58, ICE, f, 90 - k * 9, 64)
            }
        }
        title(g, "TGOAL", f, 16, kit)
    }

    private fun ripple(g: LedGrid, kit: Art.Kit, f: Int) {
        val hit = 6
        bowl(g, kit, f, dim = .15f, roar = f >= hit)
        val nx = 10; val ny = 22
        val bx = 86f; val by = 20f
        // The twine: every pixel is taken from where a fading wave pushed it.
        val t = f - hit
        g.shape()
        for (y in 0 until 66) for (x in 0 until 108) {
            var sx = x; var sy = y
            if (t >= 0 && x in 5..102 && y > 5) {
                val dx = x - bx; val dy = y - by; val d = hypot(dx, dy)
                val w = 9.0 * exp(-t / 7.0) * sin(d / 5.5 - t * 1.15) * exp(-d / 46.0) + 7.0 * exp(-t / 4.0) * exp(-d * d / 260.0)
                sx = (x - w * dx / (d + 1)).toInt().coerceIn(5, 102); sy = (y - w * dy / (d + 1)).toInt().coerceIn(5, 64)
            }
            Art.pixel("net", 0, sx, sy, kit).let { if (it != 0) g.put(nx + x, ny + y, it) }
        }
        if (t in 0..3) Art.light(g, WHITE, 0, 0, COLS, ART) { x, y -> .9f - t * .2f - hypot(x - nx - bx, y - ny - by) / 26f }
        // The goalie drops, a beat too late.
        shadow(g, 56, 44)
        hero(g, if (f < 3) "goalie" else "fly", 0, -10, Art.visitors)
        if (f < hit) {
            val k = f.toFloat() / hit
            Art.draw(g, "puck", f, (-6 + (nx + bx + 6) * k).toInt() - 13, (88 + (ny + by - 88) * k).toInt() - 13, kit, bottom = ART)
        } else Art.draw(g, "puck", if (t < 7) t else 7, (nx + bx).toInt() - 13, minOf(ny + by.toInt() - 13 + t * t, ICE - 19), kit, bottom = ART)
        // And his water bottle goes up off the top of the net.
        if (t in 0..14) {
            val x = 78 + t * 2; val y = 16 - t * 5 + (t * t * .55f).toInt()
            g.shape()
            for (i in 0 until 6) { val c = if (i == 0) 0xFFE22232.toInt() else if (i == 3) kit.main else 0xFFE8F2FA.toInt(); if (t % 2 == 0) { g.put(x, y + i, c); g.put(x + 1, y + i, c); g.put(x + 2, y + i, c) } else { g.put(x + i, y + 1, c); g.put(x + i, y + 2, c); g.put(x + i, y + 3, c) } }
            for (i in 0 until 7) g.put(x - 2 - i, y + 4 + (PixelArt.rand(i + f * 9) * 8).toInt(), 0xFF9CD0F6.toInt())
        }
        title(g, "TGOAL", f, 14, kit)
    }

    // ---------- specials ----------

    private val CAPS = listOf(0xFFE8283C.toInt(), 0xFF3A6FE8.toInt(), 0xFFF0F0F0.toInt(), 0xFF2E9E5E.toInt(), 0xFFFFB81C.toInt(), 0xFF8A6CD8.toInt())

    /** Caps rain onto the ice and pile up; the more goals, the more hats. */
    private fun hatTrick(g: LedGrid, kit: Art.Kit, f: Int, goals: Int) {
        bowl(g, kit, f)
        shadow(g, 62, 40)
        hero(g, "slide", if ((f / 4) % 2 == 0) 1 else 2, 4, kit)
        val name = when (goals) { 3 -> "THAT"; 4 -> "TG4"; 5 -> "TG5"; else -> "TG6" }
        val n = (20 + (goals - 3) * 7).coerceAtMost(48)
        val heights = IntArray(COLS + 28)
        fun caps(front: Boolean) {
            for (i in 0 until n) {
                if ((i % 3 != 0) == front) continue
                val x = (PixelArt.rand(i * 11 + 3) * (COLS - 20)).toInt() - 4
                val start = (PixelArt.rand(i * 11 + 5) * 15).toInt()
                if (f < start) continue
                val speed = 7 + (PixelArt.rand(i * 11 + 7) * 4).toInt()
                val land = ART - 20 - (heights.slice((x + 6).coerceAtLeast(0) until x + 20).maxOrNull() ?: 0)
                val y = minOf(-22 + (f - start) * speed, land)
                if (y == land) for (k in (x + 6).coerceAtLeast(0) until x + 20) heights[k] = (ART - 20 - y + 4).coerceAtMost(12)
                val c = if (i % 4 == 0) kit.main else CAPS[i % CAPS.size]
                Art.draw(g, "cap", if (y == land) i % 3 else i + f, x, y, Art.kit(c, if (i % 2 == 0) WHITE else 0xFF26293A.toInt()), flip = i % 2 == 0, bottom = ART)
            }
        }
        caps(front = false)
        title(g, name, f, 9, kit, y = 48)
        caps(front = true)
    }

    /** The one-timer with the man advantage, sirens going either side. */
    private fun powerPlay(g: LedGrid, kit: Art.Kit, f: Int) {
        bowl(g, kit, f, dim = .3f, roar = f >= 9)
        if (f >= 8) for ((x, s) in listOf(16 to 1, 112 to -1)) {
            val t = 2 * Math.PI * f / 8
            Art.beam(g, x, 14, kotlin.math.atan2(sin(t) * .5 + .3, cos(t) * s), .28, 110, LAMP, .8f, ART)
        }
        shadow(g, 62, 36)
        Art.draw(g, "slap", intArrayOf(0, 1, 2, 3, 3, 4, 5, 6, 7)[f.coerceAtMost(8)], 0, ICE - FEET + ((f - 8) * 4).coerceIn(0, 18), kit, bottom = ART)
        if (f in 5..8) spray(g, 74 + (f - 5) * 6, ICE, f, 40, 26)
        if (f in 6..9) {
            val x = 82 + (f - 6) * 16
            Art.draw(g, "puck", f, x - 13, ICE - 24 - (f - 6) * 9, kit, bottom = ART)
            Art.light(g, FROST, 60, 40, x, ICE) { px, py -> if (kotlin.math.abs(py - (ICE - 11 - (px - 82) * 9 / 16)) < 2) (px - 60) / 60f else 0f }
        }
        Art.draw(g, "mlamp", f, -2, 0, kit); Art.draw(g, "mlamp", f + 4, 94, 0, kit)
        title(g, "TPP", f, 10, kit)
    }

    /** The goalie races for the bench as the puck slides, all alone, into the open net. */
    private fun emptyNet(g: LedGrid, kit: Art.Kit, f: Int) {
        val home = 17
        bowl(g, kit, f, dim = .1f, roar = f >= home)
        val px = (-8 + f * 6).coerceAtMost(84)
        val bulge = if (f >= home) 5.0 * exp(-(f - home) / 3.0) else 0.0
        g.shape()
        for (y in 0 until 66) for (x in 0 until 108) {
            val d = hypot(x - 40f, y - 58f)
            val sx = if (x > 5) (x - bulge * exp(-d / 14.0) * sin(d / 3.0 - f)).toInt().coerceIn(5, 107) else x
            Art.pixel("net", 0, sx, y, kit).let { if (it != 0) g.put(50 + x, ICE - 65 + y, it) }
        }
        val gx = 54 - f * 9
        if (gx > -96) { shadow(g, gx + 48, 24, ICE - 1); Art.draw(g, "leave", f, gx, ICE - 77, Art.visitors, flip = true, bottom = ART) }
        shadow(g, px + 13, 9)
        Art.draw(g, "puck", 7, px, ICE - 18, kit, bottom = ART)
        if (f < home) { g.shape(); for (i in 1..9) g.put(px - i * 3, ICE - 4 - i % 2, FROST) }
        title(g, "TEN", f, 12, kit, y = 2)
    }

    /** Fireworks over the building, their light on the ice, and the milestone in block letters. */
    private fun milestone(g: LedGrid, kit: Art.Kit, f: Int, label: String) {
        bowl(g, kit, f, dim = .55f)
        val colors = listOf(kit.main, PixelArt.GOLD, 0xFF4AB8FF.toInt(), 0xFFE05CC0.toInt(), WHITE)
        for (b in 0 until 6) {
            val age = f - b * 4
            if (age !in 0..11) continue
            val x = listOf(98, 74, 112, 88, 16, 104)[b]; val y = listOf(22, 14, 30, 26, 16, 16)[b]
            val c = colors[b % colors.size]
            if (age < 3) { g.shape(); for (k in 0 until 8) g.put(x, y + 30 - age * 10 + k, Art.mix(WHITE, c, k / 8f)); continue }
            val r = (age - 1) * 3.8f
            Art.light(g, c, x - 40, y - 40, x + 40, ART) { px, py -> (.85f - age * .05f) - hypot((px - x).toFloat(), (py - y).toFloat()) / 60f }
            g.shape()
            for (k in 0 until 30) {
                val a = k * 6.283 / 30; val rr = r * (.75f + .35f * PixelArt.rand(b * 90 + k))
                for (tail in 0..3) {
                    val q = rr - tail * 2.4f
                    if (q > 0) { val yy = y + (sin(a) * q * .9).toInt() + age * age / 14; if (yy in 0 until ART) g.put(x + (cos(a) * q).toInt(), yy, Art.mix(if (tail == 0) WHITE else c, 0xFF0A0A1C.toInt(), (tail * .14f + (age - 3) * .05f).coerceAtMost(.9f))) }
                }
            }
        }
        shadow(g, 40, 40)
        hero(g, "slide", if (f < 6) 0 else if ((f / 4) % 2 == 0) 1 else 2, -18, kit)
        if (f >= 9) {
            // The number big, what it counts under it.
            val drop = DROP[(f - 9).coerceAtMost(DROP.size - 1)]
            Art.light(g, 0xFF05060F.toInt(), 0, 40, COLS, ART) { _, yy -> ((yy - 40) / 26f).coerceAtMost(.85f) }
            val number = label.substringBefore(' '); val rest = label.substringAfter(' ', "")
            Art.bigCenter(g, number, 49 + drop, 3, kit)
            Art.bigCenter(g, rest, 77 + drop, if (PixelFont.width(rest, 2) <= COLS - 6) 2 else 1, kit)
        }
    }

    // ---------- for the notification ----------

    /** The special goals in a 128 x 44 notification: a picture, then the words. */
    fun beats(special: GoalSpecial, teamAbbrev: String): List<LedGrid> {
        val kit = Art.kitOf(teamAbbrev)
        val word = when (special) {
            is GoalSpecial.HatTrick -> when (special.goals) { 3 -> "THAT"; 4 -> "TG4"; 5 -> "TG5"; else -> "TG6" }
            is GoalSpecial.PowerPlay -> "TPP"
            is GoalSpecial.EmptyNet -> "TEN"
            is GoalSpecial.Milestone -> null
        }
        fun ice(dim: Float) = LedGrid(COLS, HockeyBoard.ROWS).also { Art.draw(it, "rinkroar", 0, 0, -18, kit); Art.shade(it, dim) }
        val picture = ice(.1f).also { g ->
            if (special is GoalSpecial.EmptyNet) { Art.draw(g, "mnet", 0, 86, 14, kit); Art.draw(g, "puck", 7, 70, 20, kit); Art.draw(g, "mleave", 0, 4, -4, Art.visitors, flip = true) }
            else for (x in listOf(-2, 34, 70)) Art.draw(g, "mjump", if (x == 34) 3 else 5, x, -8, kit, flip = x == 70)
            if (special is GoalSpecial.HatTrick) for (i in 0 until 9) Art.draw(g, "cap", i, i * 13 - 2, 2 + (PixelArt.rand(i) * 20).toInt(), Art.kit(CAPS[i % CAPS.size], WHITE))
        }
        val words = ice(.55f).also { g ->
            if (word != null) Art.draw(g, word, 0, 1, 7, kit)
            else { val label = (special as GoalSpecial.Milestone).label; val s = if (PixelFont.width(label, 2) <= COLS - 6) 2 else 1; Art.bigCenter(g, label, if (s == 2) 15 else 18, s, kit) }
        }
        return listOf(picture, words)
    }
}
