package com.dk.assistant

import com.dk.assistant.dkai.core.EnergyCore
import com.dk.assistant.dkai.core.EnergyShaders
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 7 दिसंबर 2026 (मालिक: "Energy Core छोटा - पूरी स्क्रीन, फ़ोन / टैबलेट के हिसाब से, DK बिंदुओं से"). */
class EnergyCoreFullTest {
    private fun fits(w: Int, h: Int, k: Float = 1f): FloatArray {
        val o = FloatArray(3); EnergyCore.scene(w, h, k, o)
        val (u, cx, cy) = Triple(o[0], o[1], o[2])
        val half = if (k <= 1f) EnergyCore.SCENE_HALF_W else EnergyCore.SCENE_VIS_W
        assertTrue("चौड़ाई में", cx - half * u >= -1f && cx + half * u <= w + 1f)
        assertTrue("ऊपर नहीं कटा", cy + EnergyCore.SCENE_TOP * u <= h + 1f)
        assertTrue("platform नीचे की पट्टी से ऊपर", cy + EnergyCore.SCENE_BOT * u >= h * EnergyCore.SCENE_FLOOR - 1f)
        return o
    }

    @Test fun phonePortraitFillsWidth() {
        val o = fits(1080, 1700)
        // पहले: ~690px डिब्बा (इकाई ~345px). अब पूरी चौड़ाई = इकाई ~700px (दोगुने से ज़्यादा बड़ा)
        assertTrue(o[0] > 650f)
        assertEquals(540f, o[1], 0.5f)
    }

    @Test fun tabletAndLandscapeLimitedByHeight() {
        val land = fits(2400, 1100)
        assertTrue("ऊँचाई से तय", land[0] < 2400f * 0.98f / (2f * EnergyCore.SCENE_HALF_W))
        val tab = fits(1600, 2200)
        assertTrue(tab[0] > fits(1080, 1700)[0])
    }

    @Test fun sizeSettingScalesButNeverCuts() {
        val small = fits(1080, 1700, 0.6f); val def = fits(1080, 1700, 1f); val big = fits(1080, 1700, 1.4f)
        assertTrue(small[0] < def[0] && big[0] > def[0])
        val vp = IntArray(4)
        EnergyCore.orbViewport(def[0], def[1], def[2], vp)
        assertEquals(vp[2], vp[3])
        assertTrue("गोला platform के ऊपर", vp[1] > def[2] + EnergyCore.PLAT_Y * def[0])
        val o = FloatArray(3); EnergyCore.scene(0, 0, 1f, o); assertTrue("0 साइज़ पर भी crash नहीं", o[0] >= 1f)
    }

    @Test fun dkMadeOfDotsInsideSphere() {
        val fs = EnergyShaders.ENERGY_FS
        assertTrue(fs.contains("CELL") && fs.contains("dotA"))
        assertFalse("ठोस धातु वाला अक्षर नहीं", fs.contains("metal"))
        assertTrue("additive = गोले में घुला", fs.contains("o = vec4(min(c, vec3(4.0)), 0.0)"))
        assertTrue(EnergyShaders.STREAM_VS.contains("uOff"))
        val s = listOf(File("src/main/java/com/dk/assistant/dkai/DkaiScreen.kt"), File("app/src/main/java/com/dk/assistant/dkai/DkaiScreen.kt")).first { it.exists() }.readText()
        assertTrue(s.contains("avatarArea(showAv || showSpirit || full || energyFull, k)"))
        assertTrue(s.contains("v.energyK = k"))
    }
}
