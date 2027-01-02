package com.dk.assistant.caption

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 2 जनवरी 2027 (मालिक): चंदू के पास वाला बात-बॉक्स - बात हो तभी दिखे, खत्म पर धीरे से जाए; पहले छोटा, शब्दों के साथ थोड़ा-थोड़ा
 * बड़ा (4 हिंदी शब्द तक), फिर नीचे की लाइन, 3 लाइन के बाद अंदर स्क्रॉल; DK लाइव बंद हो और notification बोला तो वह भी लिखा आए.
 */
class CaptionBoxJan02Test {
    private fun src(p: String) = listOf("src/main/java/com/dk/assistant/$p", "app/src/main/java/com/dk/assistant/$p").map(::File).first { it.exists() }.readText()

    @Test fun widthGrowsWithTextUpToFourWords() {
        assertEquals(40f, CaptionCore.fitWidth(listOf(10f), 40f, 200f))           // एक अक्षर = सबसे छोटा
        assertEquals(120f, CaptionCore.fitWidth(listOf(120f, 60f), 40f, 200f))    // सबसे लंबी लाइन जितना
        assertEquals(200f, CaptionCore.fitWidth(listOf(900f), 40f, 200f))         // 4 शब्द से ज़्यादा नहीं - नीचे की लाइन
        assertEquals(40f, CaptionCore.fitWidth(emptyList(), 40f, 200f))
        assertEquals(4, CaptionCore.FIT_WORDS)
        assertEquals(4, CaptionCore.FIT_SAMPLE.split(' ').size)
        assertEquals(3, CaptionCore.MAX_LINES)
    }

    @Test fun showsOnlyWhileTalking() {
        assertTrue(CaptionCore.activeNow(speaking = true, hearing = false, sinceChangeMs = 99_999))
        assertTrue(CaptionCore.activeNow(speaking = false, hearing = true, sinceChangeMs = 1_000))
        assertFalse("पीछे का शोर + पुरानी बात = नहीं", CaptionCore.activeNow(false, true, CaptionCore.LISTEN_KEEP_MS + 1))
        assertFalse(CaptionCore.activeNow(false, false, 0))
        assertTrue(CaptionCore.HOLD_MS in 1_000L..2_000L)
        assertFalse(CaptionCore.wanted(true, false, true, false, CaptionCore.HOLD_MS + 1))
    }

    @Test fun smoothWiring() {
        val lc = src("caption/LiveCaption.kt")
        assertTrue(lc.contains("resize(s, fitW(s, tv, sb))"))
        assertTrue(lc.contains("android.animation.ValueAnimator.ofFloat(0f, 1f)") && lc.contains("CaptionCore.GROW_MS"))
        assertTrue(lc.contains("CaptionCore.activeNow("))
        assertTrue(lc.contains("scaleX(0.9f)") && lc.contains("scaleX(1f)"))
        // पुराना: 3 लाइन की ऊँचाई + नई लाइन तक नीचे स्क्रॉल
        assertTrue(lc.contains("tv.lineHeight * CaptionCore.MAX_LINES") && lc.contains("fullScroll(View.FOCUS_DOWN)"))
        val ns = src("NotifSpeak.kt")
        // 2 जनवरी 2027 (मालिक ने बाद में बदला): मैसेज का एलान पट्टी में नहीं, सिर्फ़ बोलकर
        assertFalse(ns.contains("CaptionBus.dk(say)"))
        assertTrue(ns.contains("svc.speaker.speak(say)"))
    }
}
