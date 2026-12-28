package com.dk.assistant

import com.dk.assistant.dkai.DkaiOrbs
import com.dk.assistant.dkai.core.CoreLook
import com.dk.assistant.dkai.core.CoreQuality
import com.dk.assistant.dkai.core.CoreState
import com.dk.assistant.dkai.core.EnergyCore
import com.dk.assistant.dkai.core.EnergyShaders
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs

/** 7 दिसंबर 2026 (मालिक: "DKAI Particle-Based 3D Energy Core") */
class EnergyCoreDec07Test {
    private fun src(rel: String): String = listOf(File("src/main/java/com/dk/assistant/$rel"), File("app/src/main/java/com/dk/assistant/$rel"))
        .first { it.exists() }.readText()

    @Test fun colorModes() {
        val mine = listOf(0xFF0000, 0x00FF00, 0x0000FF)
        assertArrayEquals(intArrayOf(0xFF0000), EnergyCore.colors(EnergyCore.SINGLE, mine))
        assertArrayEquals(intArrayOf(EnergyCore.DEF_SINGLE), EnergyCore.colors(EnergyCore.SINGLE, emptyList()))
        assertArrayEquals(intArrayOf(0xFF0000, 0x00FF00), EnergyCore.colors(EnergyCore.DUAL, mine))
        assertEquals(2, EnergyCore.colors(EnergyCore.DUAL, listOf(0x123456)).size)
        assertEquals(7, EnergyCore.colors(EnergyCore.SEVEN, mine).size)
        assertEquals(0, EnergyCore.colors(EnergyCore.RAINBOW, mine).size)
        assertArrayEquals(mine.toIntArray(), EnergyCore.colors(EnergyCore.GRADIENT, mine))
        assertArrayEquals(EnergyCore.DEF_GRADIENT, EnergyCore.colors(EnergyCore.GRADIENT, emptyList()))
        assertEquals(EnergyCore.DEFAULT_MODE, EnergyCore.validMode("बेकार"))
        assertEquals(5, EnergyCore.MODES.size)
    }

    @Test fun paletteIsSmoothAndInRange() {
        for (m in EnergyCore.MODES.map { it.first }) {
            val c = EnergyCore.colors(m, listOf(0x2563EB, 0xA855F7))
            val a = FloatArray(21); val b = FloatArray(21)
            EnergyCore.fill(c, m, 100f, a); EnergyCore.fill(c, m, 100.016f, b)
            for (i in 0 until 21) {
                assertTrue("$m $i", a[i] in 0f..1f)
                assertTrue("कोई झटका नहीं ($m)", abs(a[i] - b[i]) < 0.02f)
            }
        }
        val one = FloatArray(21)
        EnergyCore.fill(intArrayOf(0x22D3EE), EnergyCore.SINGLE, 50f, one)
        for (i in 1 until 7) assertEquals(one[0], one[i * 3], 1e-4f)
    }

    @Test fun lookGetsChosenColorsKeepsMotion() {
        val look = CoreLook.copy(CoreState.LISTENING)
        val rot = look[CoreLook.ROT]
        val pal = FloatArray(21)
        EnergyCore.fill(intArrayOf(0xFF0000), EnergyCore.SINGLE, 0f, pal)
        EnergyCore.tintLook(look, pal)
        assertEquals(1f, look[CoreLook.C0], 1e-4f)
        assertEquals(0f, look[CoreLook.C0 + 1], 1e-4f)
        assertEquals(rot, look[CoreLook.ROT], 0f)
        assertTrue(look[CoreLook.RING_A] >= EnergyCore.RING_GLOW)
    }

    @Test fun orbSitsAbovePlatformInsideView() {
        val vp = IntArray(4)
        EnergyCore.orbViewport(600, 600, vp)
        assertEquals(vp[2], vp[3])
        assertTrue(vp[0] >= 0 && vp[1] >= 0 && vp[0] + vp[2] <= 600 && vp[1] + vp[3] <= 600)
        assertTrue("गोला ऊपर (GL में y नीचे से)", vp[1] + vp[3] / 2 > 300)
        assertTrue("platform गोले के नीचे", EnergyCore.PLAT_Y < EnergyCore.ORB_Y - EnergyCore.ORB_R)
    }

    @Test fun streamParticlesFixedAndDeterministic() {
        val n = EnergyCore.streamCount(CoreQuality.HIGH)
        val a = FloatArray(n * EnergyCore.STREAM_STRIDE); val b = FloatArray(a.size)
        assertEquals(n, EnergyCore.buildStream(n, a)); EnergyCore.buildStream(n, b)
        assertTrue(a.contentEquals(b))
        for (i in 0 until n) { val o = i * 4; assertTrue(a[o] in 0f..1f && a[o + 1] in 0f..1f && a[o + 2] > 0f && a[o + 3] > 0f) }
        for (q in CoreQuality.entries) assertTrue(EnergyCore.streamCount(q) <= 300)
    }

    @Test fun slowOrHotPhoneGoes30FpsThenLowerResThenBack() {
        val ad = EnergyCore.Adapt()
        assertFalse(ad.window(16.7f, 3f, atLowest = false, hot = false))
        assertFalse(ad.half)
        ad.window(16.7f, 3f, atLowest = false, hot = true)
        assertTrue("गर्म = 30 FPS", ad.half)
        assertTrue("फिर भी गर्म = कम resolution", ad.window(33f, 3f, atLowest = false, hot = true))
        assertEquals(EnergyCore.Adapt.LOW_RES, ad.res, 0f)
        var resBack = false
        repeat(8) { if (ad.window(33f, 3f, atLowest = false, hot = false)) resBack = true }
        assertTrue(resBack); assertEquals(1f, ad.res, 0f)
        repeat(8) { ad.window(33f, 3f, atLowest = false, hot = false) }
        assertFalse("ठीक = धीरे-धीरे फिर 60 FPS", ad.half)
        assertFalse("तेज़ फ़ोन पर सिर्फ़ धीमी क्वालिटी से नहीं", EnergyCore.Adapt().apply { window(25f, 3f, atLowest = false, hot = false) }.half)
        assertTrue(EnergyCore.hot(2)); assertFalse(EnergyCore.hot(1))
    }

    @Test fun shadersAreProceduralNoImages() {
        for (s in listOf(EnergyShaders.STREAM_VS, EnergyShaders.ENERGY_FS)) {
            assertTrue(s.startsWith("#version 300 es\n"))
            assertFalse("कोई texture / तस्वीर नहीं", s.contains("sampler"))
        }
        assertTrue(EnergyShaders.ENERGY_FS.contains("float dk(vec2 p)"))
        assertTrue(EnergyShaders.ENERGY_FS.contains("uniform vec3 uPal[7]"))
        val r = src("dkai/core/EnergyRenderer.kt")
        assertFalse(r.contains("Bitmap") || r.contains("MediaPlayer") || r.contains("Movie"))
        val draw = r.substringAfter("fun draw(").substringBefore("fun release()")
        for (bad in listOf("FloatArray(", "floatArrayOf(", "IntArray(", "buf(")) assertFalse("draw में $bad", draw.contains(bad))
        assertTrue(r.contains("glDeleteBuffers") && r.contains("glDeleteProgram"))
    }

    @Test fun wiredIntoHomeAndSettings() {
        assertTrue(DkaiOrbs.ORBS.any { it.first == DkaiOrbs.ENERGY })
        assertEquals(DkaiOrbs.ENERGY, DkaiOrbs.valid("energy"))
        assertEquals(3, DkaiOrbs.palette(DkaiOrbs.ENERGY).size)
        val v = src("dkai/core/DKCoreView.kt")
        assertTrue(v.contains("@Volatile var energy: Boolean = false"))
        assertTrue(v.contains("releaseEnergy()"))
        val s = src("dkai/DkaiScreen.kt")
        assertTrue(s.contains("val energy = DkaiOrbs.get(c) == DkaiOrbs.ENERGY && !coreFailed"))
        assertTrue(s.contains("v.energy = energy"))
        val l = src("SettingsLook.kt")
        // 27 दिसंबर 2026 (मालिक: "होम कैरेक्टर के पुराने विकल्प हटाओ"): Energy Core अब सिर्फ़ "DKAI का orb" सूची में (ऊपर जाँचा),
        // "होम कैरेक्टर" की जाली में सिर्फ़ 10 नए कैरेक्टर
        assertTrue(l.contains("val items = H.list(this)"))
        assertFalse(l.contains("O.ENERGY, O.SPIRIT_FEMALE"))
        // 28 दिसंबर 2026: अलग खाना नहीं - "DKAI का orb" के अंदर वही रंग-चुनाव
        assertTrue(l.contains("orbPart(box, \"DK Energy Core के रंग\""))
    }
}
