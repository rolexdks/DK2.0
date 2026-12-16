package com.dk.assistant

import com.dk.assistant.ui.ClayCard
import com.dk.assistant.ui.ClayTheme
import com.dk.assistant.ui.NeonTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 16 दिसंबर 2026 (मालिक: MASTER UI RESKIN - Soft Neumorphism + Liquid Orange, सिर्फ़ रूप, कोई logic नहीं) */
class LiquidOrangeDec16Test {
    private val k = ClayTheme.tokens(ClayTheme.LIQUID)

    @Test fun specColours() {
        assertEquals(0xFFF2F0EC.toInt(), ClayTheme.LIQUID.bg)
        assertEquals(ClayTheme.LIQUID.bg, ClayTheme.LIQUID.surface)
        assertEquals(0xFF1E1E1E.toInt(), k.text)
        assertEquals(0xFFFF8C42.toInt(), k.accentTop)
        assertEquals(0xFFFF5E3A.toInt(), k.accentBottom)
        assertEquals(0xFFFFFFFF.toInt(), k.onAccent)
        assertEquals(0x4D, (k.glow ushr 24) and 0xFF)
        assertEquals(0xFF6B35, k.glow and 0xFFFFFF)
        assertTrue(ClayTheme.LIQUID.light && ClayTheme.LIQUID.raised)
    }

    @Test fun readable() {
        val bg = ClayTheme.LIQUID.bg
        assertTrue(NeonTheme.contrast(k.text, bg) >= 7.0)
        assertTrue(NeonTheme.contrast(k.sub, bg) >= 4.5)
        assertTrue(NeonTheme.contrast(k.gray, bg) >= 4.5)
        assertTrue(NeonTheme.contrast(k.hint, bg) >= 3.0)
        assertTrue("पुराने नियॉन शीर्षक का नारंगी", NeonTheme.contrast(PlainLook.LIQUID_TITLE, bg) >= 3.0)
    }

    @Test fun depthFromShadows() {
        val bg = ClayTheme.LIQUID.bg
        assertTrue(NeonTheme.luminance(k.shadowDark or (0xFF shl 24)) < NeonTheme.luminance(bg))
        assertTrue(NeonTheme.luminance(k.shadowLight or (0xFF shl 24)) > NeonTheme.luminance(bg))
        assertTrue(NeonTheme.luminance(k.well) < NeonTheme.luminance(bg))   // धँसे खाने ज़रा गहरे
        val (off, blur) = ClayCard.liquidShadow(10f)
        assertTrue("परछाईं view से बाहर न कटे", off + blur <= 10f + 1e-3f)
    }

    @Test fun oldThemesUntouched() {
        assertEquals(8, ClayTheme.ALL.size)
        assertFalse(ClayTheme.ALL.contains(ClayTheme.LIQUID))
        assertTrue(ClayTheme.ALL.none { it.raised })
        assertEquals(ClayTheme.LIQUID, ClayTheme.PICK.first())
        assertEquals(ClayTheme.ALL, ClayTheme.PICK.drop(1))
        assertEquals(ClayTheme.LIQUID, ClayTheme.of("liquid_orange"))
        assertEquals(ClayTheme.MIDNIGHT, ClayTheme.of("nahi-hai"))
    }

    @Test fun liquidOrbWave() {
        val w = com.dk.assistant.ui.LiquidWave
        for (amp in listOf(0f, 0.5f, 1f)) for (i in 0 until 64) for (tt in listOf(0f, 1.7f, 9.3f)) {
            val e = w.edge(i * 0.098f, tt, amp)
            assertTrue("बूँद का किनारा हद में", e in 0.75f..1.25f)
        }
        for (i in 0 until w.RINGS) { val p = w.ringPhase(3.3f, i, 0.8f); assertTrue(p >= 0f && p < 1f) }
        assertTrue("बूँद कटोरी के अंदर", w.BLOB_K * 1.25f * 1.1f < 1f)
    }

    @Test fun calibrationAndVoiceGoLiquid() {
        fun src(p: String) = java.io.File(p).let { if (it.exists()) it else java.io.File("app/" + p) }.readText()
        val cal = src("src/main/java/com/dk/assistant/onboard/CalibrationActivity.kt")
        assertTrue(cal.contains("0xFFFF6B35.toInt() else PersonaType.DK.color"))
        assertTrue(cal.contains("liquidOrb.draw("))
        val orb = src("src/main/java/com/dk/assistant/OrbView.kt")
        assertTrue(orb.contains("ClayTheme.current.raised) { drawLiquid(c, mode, now)"))
        assertTrue(orb.contains("if (target == Shapes.NEON && !mini) { drawNeon(c, mode, now, dt); drawPersonaFx(c, now); return }"))
        val voice = src("src/main/java/com/dk/assistant/VoiceActivity.kt")
        assertTrue(voice.contains("ColorDrawable(com.dk.assistant.ui.ClayTheme.t.bg)"))
    }

    @Test fun connectorBoxesGoLight() {
        assertTrue(PlainLook.appDark(PlainLook.CN_CARD))
        assertTrue(PlainLook.appDark(PlainLook.CN_FIELD))
        assertFalse(PlainLook.appDark(0xFF000000.toInt()))
    }
}
