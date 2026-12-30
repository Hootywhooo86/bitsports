package com.bit128.bitsports.ui

import com.bit128.bitsports.nhl.NhlTeams
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ArtTest {
    private fun lum(c: Int) = (c shr 16 and 0xFF) * .3 + (c shr 8 and 0xFF) * .59 + (c and 0xFF) * .11
    private val kit = Art.kitOf("EDM")

    @Test fun everyPictureLoadsAndEveryFrameHasSomethingInIt() {
        assertTrue(Art.names.size > 70)
        for (n in Art.names) for (f in 0 until Art.frames(n)) {
            val g = LedGrid(Art.width(n), Art.height(n))
            Art.draw(g, n, f, 0, 0, kit)
            assertTrue("$n $f", g.cells.any { it != 0 })
        }
    }

    /** A name typed wrong draws nothing without complaint, so check every one the code uses. */
    @Test fun everyPictureTheAppAsksForExists() {
        val asked = java.io.File("src/main/java").walk().filter { it.extension == "kt" }.flatMap { f ->
            Regex("""(?:Art\.draw\(\w+|Art\.pixel\(|man\(g|hero\(g|title\(g)[^"\n]*"(\w+)"""").findAll(f.readText()).map { it.groupValues[1] }
        }.toSet()
        assertTrue(asked.size > 20)
        assertEquals(emptySet<String>(), asked - Art.names)
        for (n in listOf("icHome", "icSports", "icFantasy", "icLog", "icSettings", "jersey", "s20", "s29", "s37", "s44", "s52", "mark", "rays", "THAT", "TG4", "TG5", "TG6")) assertTrue(n, n in Art.names)
    }

    @Test fun jerseysShowOnBlackForEveryTeam() {
        for (t in NhlTeams.all) {
            val k = Art.kitOf(t.abbrev)
            assertTrue("${t.abbrev} body", lum(k.px[2 * 8 + 4]) > 18)
            assertTrue("${t.abbrev} light side", lum(k.px[2 * 8 + 6]) > lum(k.px[2 * 8 + 1]) + 25)
        }
    }

    @Test fun shadesRunFromDarkToLight() {
        val r = Art.ramp(0xFFFC4C02.toInt())
        for (i in 1..6) assertTrue(lum(r[i]) > lum(r[i - 1]))
        // Shadows lean blue: less red for each bit of blue than the lit side.
        assertTrue((r[0] and 0xFF).toDouble() / (r[0] shr 16 and 0xFF) > (r[4] and 0xFF).toDouble() / (r[4] shr 16 and 0xFF))
    }

    @Test fun flippingMirrors() {
        val a = LedGrid(60, 48).also { Art.draw(it, "mskate", 0, 0, 0, kit) }
        val b = LedGrid(60, 48).also { Art.draw(it, "mskate", 0, 0, 0, kit, flip = true) }
        for (y in 0 until 48) for (x in 0 until 60) assertEquals(a[x, y], b[59 - x, y])
    }

    @Test fun theArenaIsAlwaysFullAndMoves() {
        for (m in ArenaScene.Mode.values()) for (l in HouseLights.values()) {
            val s = ArenaScene.Scene(m, kit, Art.kitOf("CGY"), l)
            for (f in 0 until ArenaScene.RUSH * 2 step 5) assertFalse("$m $l $f", ArenaScene.build(s, f).cells.any { it == 0 })
            assertFalse("$m $l", ArenaScene.build(s, 30).cells.contentEquals(ArenaScene.build(s, 36).cells))
        }
    }

    @Test fun bigPlaysAreShownThenOver() {
        val s = ArenaScene.Scene(ArenaScene.Mode.RUSH, kit, Art.kitOf("CGY"))
        for (k in HockeyBoard.Flash.Kind.values()) for (home in listOf(true, false)) {
            val f = HockeyBoard.Flash(k, home, -1, 5)
            assertFalse(ArenaScene.build(s, 50, f, 10).cells.contentEquals(ArenaScene.build(s, 50).cells))
            assertTrue(ArenaScene.build(s, 50, f, ArenaScene.PLAY).cells.contentEquals(ArenaScene.build(s, 50).cells))
        }
    }

    @Test fun theWaveGoesRoundThenRests() {
        assertNotNull(ArenaScene.waveAt(10))
        assertNull(ArenaScene.waveAt(ArenaScene.WAVE_EVERY - 1))
    }
}
