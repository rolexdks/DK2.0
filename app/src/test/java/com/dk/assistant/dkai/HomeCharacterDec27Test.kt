package com.dk.assistant.dkai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs

/**
 * 27 दिसंबर 2026 (मालिक): होम के 10 नए कैरेक्टर - एक ही साझा चलन ([HomeCharacterView]).
 * तैरना, साँस, 3-5 अंश झुकाव, बोलते समय उछाल + तेज़ चमक, छूने पर छलांग, चुनते समय उभरना; बोझ कम, स्क्रीन बंद = रुका.
 */
class HomeCharacterDec27Test {
    private fun src(p: String): String =
        listOf(File("src/main/java/com/dk/assistant/$p"), File("app/src/main/java/com/dk/assistant/$p")).first { it.exists() }.readText()

    private val ts = (0 until 4000).map { it * 0.01f }

    @Test fun sway_3to5Degrees_gentle() {
        val m = ts.maxOf { abs(HomeCharacterView.swayDeg(it)) }
        assertTrue("sway $m", m in 3f..5f)
        // कोमल: 10ms में 0.1 अंश से ज़्यादा नहीं बदलता
        assertTrue(ts.zipWithNext().all { (a, b) -> abs(HomeCharacterView.swayDeg(a) - HomeCharacterView.swayDeg(b)) < 0.1f })
        assertTrue(ts.maxOf { abs(HomeCharacterView.tiltDeg(it)) } <= 8f)
    }

    @Test fun float_and_breath_subtle() {
        val dp = 3f
        assertTrue(ts.maxOf { abs(HomeCharacterView.floatPx(it, dp)) } <= 8f * dp)
        assertTrue(ts.maxOf { abs(HomeCharacterView.floatPx(it, dp)) } >= 5f * dp)
        assertTrue(ts.all { abs(HomeCharacterView.breatheK(it) - 1f) <= 0.015f })            // बहुत हल्की
        assertTrue(ts.any { HomeCharacterView.breatheK(it) > 1.01f })
    }

    @Test fun hop_and_rise() {
        assertEquals(0f, HomeCharacterView.hopPx(0f, 3f), 0.001f)
        assertEquals(0f, HomeCharacterView.hopPx(1f, 3f), 0f)
        assertTrue(HomeCharacterView.hopPx(0.5f, 3f) < -20f * 3f)                           // ऊपर छलांग
        assertEquals(0f, HomeCharacterView.riseK(0f), 0f)
        assertEquals(1f, HomeCharacterView.riseK(1f), 0f)
        assertEquals(1f, HomeCharacterView.riseK(5f), 0f)
        val r = (0..20).map { HomeCharacterView.riseK(it / 20f) }
        assertTrue(r.zipWithNext().all { (a, b) -> b >= a })                                // धीरे-धीरे, बिना झटके
    }

    @Test fun speaking_bounce_and_brighterGlow() {
        assertEquals(0f, HomeCharacterView.speakBouncePx(1.1f, 0f, 3f), 0f)                  // चुप = नहीं उछलता
        assertTrue((0 until 100).any { HomeCharacterView.speakBouncePx(it * 0.01f, 1f, 3f) < -10f })
        assertTrue((0 until 100).all { HomeCharacterView.speakBouncePx(it * 0.01f, 1f, 3f) >= -5f * 3f - 0.01f })
        val idle = ts.maxOf { HomeCharacterView.glowAlpha(false, 0f, it) }
        assertTrue(HomeCharacterView.glowAlpha(true, 0f, 0f) > idle)
        assertTrue(HomeCharacterView.glowAlpha(true, 1f, 0f) > HomeCharacterView.glowAlpha(true, 0f, 0f))
        assertTrue(HomeCharacterView.glowAlpha(true, 1f, 0f) <= 255f)
    }

    @Test fun scale_neverCut_neverStretched_notTooBig() {
        // छोटा फ़ोन: पूरा अंदर
        val s1 = HomeCharacterView.scaleFor(720f, 700f, 323f, 533f)
        assertTrue(323f * s1 <= 720f && 533f * s1 <= 700f)
        // टैबलेट: बहुत जगह हो तब भी असली पिक्सल के 1.5 गुने से ज़्यादा नहीं
        assertEquals(HomeCharacterView.MAX_UP, HomeCharacterView.scaleFor(1600f, 2200f, 323f, 533f), 0f)
        assertTrue(HomeCharacterView.MAX_UP <= 1.5f)
        // एक ही पैमाना दोनों तरफ़ (न खिंचे) - कोड में drawBitmap एक ही s से
        val v = src("dkai/HomeCharacterView.kt")
        assertTrue(v.contains("val bw = b.width * s; val bh = b.height * s"))
        assertTrue(v.contains("inScaled = false"))
        for (bad in listOf("createScaledBitmap", "compress(", "ColorMatrix", "setColorFilter", "BlurMaskFilter")) assertFalse(bad, v.contains(bad))
    }

    @Test fun lowLoad_pausesWhenHiddenOrScreenOff() {
        val v = src("dkai/HomeCharacterView.kt")
        assertTrue(v.contains("Choreographer.getInstance().postFrameCallback(frame)"))
        assertTrue(v.contains("override fun onWindowVisibilityChanged"))
        assertTrue(v.contains("override fun onVisibilityAggregated"))
        assertTrue(v.contains("override fun onDetachedFromWindow() { stop()"))
        assertTrue(v.contains("REDUCED_FRAME_NS"))
        val d = src("dkai/DkaiScreen.kt")
        assertTrue(d.contains("if (::centerChar.isInitialized) centerChar.pause()"))
        assertTrue(d.contains("if (::centerChar.isInitialized) centerChar.resume()"))
        assertTrue(d.contains("centerChar.hop()"))
    }

    @Test fun oneSharedCode_forAllTen() {
        assertTrue(HomeAvatars.BUNDLED.all { it.char })
        val d = src("dkai/DkaiScreen.kt")
        assertTrue(d.contains("if (av != null && av.char && renderChar(av)) return"))
        assertTrue(d.contains("if (!centerChar.show(av)) return false"))
        // होम पर पुराने रास्ते (ORB / Core / दोस्त 3D / AI महिला) कैरेक्टर के साथ नहीं
        val r = d.substringAfter("private fun renderChar").substringBefore("\n    /** लाइव टेक्स्ट बॉक्स")
        assertTrue(r.contains("centerCore = null") && r.contains("centerMascot = null") && r.contains("h.hideAll()"))
    }

    @Test fun smallPhoneReserveIsCapped() {
        // छोटा फ़ोन: आरक्षित जगह 30% तक - कैरेक्टर सिकुड़कर बहुत छोटा न हो; बड़े फ़ोन पर वही आरक्षण
        assertEquals(300f, HomeCharacterView.reserveFor(1000f, 600f), 0.01f)
        assertEquals(200f, HomeCharacterView.reserveFor(1000f, 200f), 0.01f)
        assertEquals(0f, HomeCharacterView.reserveFor(1000f, -5f), 0.01f)
    }
}
