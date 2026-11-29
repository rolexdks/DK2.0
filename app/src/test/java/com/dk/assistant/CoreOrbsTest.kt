package com.dk.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * 29 नवंबर 2026 (मालिक: "prompt वाले छोटे-छोटे पार्टिकल से बने 7 ORB बनाओ, ओर्ब का आकार वाली सूची में डालो, बोलते / सोचते /
 * सुनते / रुके हुए समय अलग बदलाव - रंग भी"): 7 Core ORB.
 */
class CoreOrbsTest {
    private val CORES = CoreOrbs.STYLES.map { it.first }
    private val out = FloatArray(4)

    @Test fun sevenCoreOrbs_inTheOrbShapeList() {
        assertEquals(7, CORES.size)
        val keys = Shapes.STYLES.map { it.first }
        for (k in CORES) { assertTrue(k in keys); assertEquals(k, Shapes.valid(k)); assertTrue(StateOrbs.has(k)); assertTrue(StateOrbs.code(k) > 100) }
        assertEquals("नाम अलग", keys.size, keys.toSet().size)
        assertEquals(CoreOrbs.DK, CORES[0]); assertEquals("सूची में सबसे ऊपर", CORES, keys.take(7))
        assertTrue(CoreOrbs.STYLES[0].second.contains("DK Core"))
        // पुराने 5 हालत वाले ORB वैसे ही
        assertEquals(5, StateOrbs.STYLES.size)
    }

    @Test fun everyStateHasItsOwnColorAndMotion_sameDots() {
        for (s in CORES) {
            val cols = (0..3).map { StateOrbs.colors(s, it)[0] }
            assertEquals("$s - चारों हालत के रंग अलग", 4, cols.toSet().size)
            val codes = (0..3).map { StateOrbs.code(StateOrbs.key(s, it)) }
            assertEquals("$s - चारों हालत की चाल अलग", 4, codes.toSet().size)
            // हालत बदलने पर डॉट बिखरते नहीं - वही बनावट
            val a = Shapes.make(StateOrbs.key(s, 0), 600); val b = Shapes.make(StateOrbs.key(s, 3), 600)
            for (i in 0 until 600) assertTrue("$s dot $i", abs(a.x[i] - b.x[i]) < 1e-5f && abs(a.y[i] - b.y[i]) < 1e-5f && abs(a.z[i] - b.z[i]) < 1e-5f)
            // चाल सच में अलग: खाली बनाम बोलना (पूरी आवाज़)
            var diff = 0
            for (i in 0 until 600) {
                StateOrbs.move(codes[0], i, a.x[i], a.y[i], a.z[i], a.anc[i], 2.3f, 1f, out); val x0 = out[0]; val l0 = out[3]
                StateOrbs.move(codes[3], i, a.x[i], a.y[i], a.z[i], a.anc[i], 2.3f, 1f, out)
                if (abs(out[0] - x0) > 1e-3f || abs(out[3] - l0) > 1e-3f) diff++
            }
            assertTrue("$s idle vs speak diff=$diff", diff > 300)
        }
        // सात ORB के खाली रंग भी आपस में अलग
        assertEquals(7, CORES.map { StateOrbs.colors(it, 0)[0] }.toSet().size)
    }

    @Test fun madeOfDots_full_inBounds_movesSafely() {
        for (s in CORES) for (st in 0..3) for (n in listOf(1400, 320, 50)) {
            val key = StateOrbs.key(s, st)
            val c = Shapes.make(key, n)
            assertEquals("$key n=$n", n, c.count)
            var bright = 0
            val code = StateOrbs.code(key)
            for (i in 0 until c.count) {
                val d = sqrt(c.x[i] * c.x[i] + c.y[i] * c.y[i] + c.z[i] * c.z[i])
                assertTrue("$key dot $i finite", d.isFinite())
                assertTrue("$key dot $i too far: $d", d <= 1.45f)
                if (c.kind[i].toInt() == 1) bright++
                for (t in listOf(0f, 1.3f, 7.7f, 333.3f)) for (amp in listOf(0f, 0.5f, 1f)) {
                    StateOrbs.move(code, i, c.x[i], c.y[i], c.z[i], c.anc[i], t, amp, out)
                    val m = sqrt(out[0] * out[0] + out[1] * out[1] + out[2] * out[2])
                    assertTrue("$key move $i finite", m.isFinite() && out[3].isFinite())
                    assertTrue("$key move $i too far: $m", m <= 1.5f)
                    assertTrue("$key brightness $i ${out[3]}", out[3] in 0f..2.5f)
                }
            }
            assertTrue("$key has glowing dots", bright > 0)
            assertTrue("$key has normal dots", bright < c.count)
        }
    }

    @Test fun hasNucleusShellAndRings() {
        val c = Shapes.make(CoreOrbs.DK, 1400)
        assertTrue("nucleus", (0 until c.count).count { c.anc[it] <= -1.5f } > 30)
        assertTrue("छल्ले", (0 until c.count).count { c.anc[it] >= 10f } > 200)
        assertTrue("अंदर के डॉट", (0 until c.count).count { c.anc[it] in 2f..3f } > 100)
        assertEquals(1, CoreOrbs.rings(CoreOrbs.SECURE))
    }

    @Test fun pickingInOrbListShowsItOnHome_noGpuSettings() {
        val look = File(if (File("src/main").exists()) "src/main/java/com/dk/assistant/SettingsLook.kt" else "app/src/main/java/com/dk/assistant/SettingsLook.kt").readText()
        val card = look.substringAfter("card(\"ओर्ब का आकार\"").substringBefore("card(\"किनारों की चमक\"")
        assertTrue(card.contains("com.dk.assistant.dkai.HomeAvatars.chooseOrb(this)"))
        assertTrue(card.contains("DkaiOrbs.set(this, if (chosen == CoreOrbs.DK)"))
    }
}
