package com.dk.assistant.agentic

import com.dk.assistant.CallSpeakerRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 2 जनवरी 2027 (मालिक):
 *  1. "Bluetooth पर बीच में बोलूँ तो DK तुरंत रुकता है, फ़ोन के speaker पर नहीं" - कॉल-mode स्पीकर (पक्का echo-cancel) अब डिफ़ॉल्ट चालू.
 *  2. "काम चल रहा है, बीच में दूसरे काम की बात = पूछे पहले करूँ या बाद में; उसी काम की बात = उसी काम में."
 */
class CutInJan02Test {
    private fun src(p: String) = listOf("src/main/java/com/dk/assistant/$p", "app/src/main/java/com/dk/assistant/$p").map(::File).first { it.exists() }.readText()

    private val cart = "ब्लिंकिट पर डाइट कोक सर्च करके कार्ट में डालो"

    // ---------------- 1. speaker पर टोकना

    @Test fun callSpeakerOnByDefault() {
        assertTrue(CallSpeakerRule.DEFAULT_ON)
        assertTrue(CallSpeakerRule.want(prefOn = CallSpeakerRule.DEFAULT_ON, bt = false, phoneCall = false))
        // Bluetooth / असली कॉल = पहले जैसा (यह हाथ नहीं लगाता)
        assertFalse(CallSpeakerRule.want(prefOn = CallSpeakerRule.DEFAULT_ON, bt = true, phoneCall = false))
        assertFalse(CallSpeakerRule.want(prefOn = CallSpeakerRule.DEFAULT_ON, bt = false, phoneCall = true))
    }

    @Test fun callSpeakerDefaultWiredEverywhere() {
        val cs = src("CallSpeaker.kt")
        assertTrue(cs.contains("Prefs.bool(c, LiveSmooth.PREF_CALL_SPEAKER, CallSpeakerRule.DEFAULT_ON)"))
        assertTrue(cs.contains("VolumeKeep.raiseCallVoice(m)"))
        assertTrue(src("SettingsVoice.kt").contains("Prefs.bool(this, LiveSmooth.PREF_CALL_SPEAKER, CallSpeakerRule.DEFAULT_ON)"))
        assertTrue(src("DkSettings.kt").contains("LiveSmooth.PREF_CALL_SPEAKER, CallSpeakerRule.DEFAULT_ON,"))
    }

    // ---------------- 2. बीच का काम

    @Test fun sameTaskTalkStaysInTask() {
        assertTrue(CutIn.related(cart, "रेड बुल भी डाल दो", "blinkit", ""))
        assertTrue(CutIn.related(cart, "नहीं, डाइट कोक की जगह कोक ज़ीरो डालो", "blinkit", ""))
        assertTrue(CutIn.related(cart, "ब्लिंकिट में मोनस्टर भी", "blinkit", "blinkit"))
    }

    @Test fun otherTaskIsNotRelated() {
        assertFalse(CutIn.related(cart, "यूट्यूब पर गाना चलाओ", "blinkit", "youtube"))
        assertFalse(CutIn.related(cart, "यूट्यूब पर भी गाना चलाओ", "blinkit", "youtube"))
        assertFalse(CutIn.related(cart, "राहुल को कॉल करो", "blinkit", ""))
        assertFalse(CutIn.related("", "रेड बुल भी डाल दो", "", ""))
    }

    @Test fun ownerOrderAnswers() {
        assertEquals(CutIn.Order.FIRST, CutIn.order("पहले ये करो"))
        assertEquals(CutIn.Order.FIRST, CutIn.order("अभी वाला रोको और नया करो"))
        assertEquals(CutIn.Order.FIRST, CutIn.order("abhi karo"))
        assertEquals(CutIn.Order.AFTER, CutIn.order("अभी वाला पूरा करके करो"))
        assertEquals(CutIn.Order.AFTER, CutIn.order("बाद में कर देना"))
        assertEquals(CutIn.Order.AFTER, CutIn.order("पहले वाला पूरा करो"))
        assertEquals(CutIn.Order.DROP, CutIn.order("रहने दो"))
        assertNull(CutIn.order("मौसम कैसा है"))
    }

    @Test fun askNoteAsksOrder() {
        val n = CutIn.askNote(cart, "यूट्यूब पर गाना चलाओ")
        assertTrue(n.startsWith("ORDER_ASK"))
        assertTrue(n.contains("पहले करूँ") && n.contains("पूरा करके बाद में"))
        assertTrue(n.contains("डाइट कोक") && n.contains("यूट्यूब"))
        assertTrue(CutIn.fresh(1_000L, 1_000L + CutIn.KEEP_MS))
        assertFalse(CutIn.fresh(1_000L, 2_000L + CutIn.KEEP_MS))
        assertFalse(CutIn.fresh(0L, 5L))
    }

    @Test fun wiredInLiveAndAgent() {
        val q = src("GeminiLiveQueue.kt")
        val at = q.indexOf("cutIn(req)?.let { return it }")
        assertTrue(at > 0)
        assertTrue(at > q.indexOf("TaskQueue.addedNote(n)") && at < q.indexOf("LensCmd.parse(req)"))
        val c = src("GeminiLiveCutIn.kt")
        assertTrue(c.contains("CutIn.askNote(cur, req)") && c.contains("agent.cancelCurrent()") && c.contains("CutIn.AFTER_NOTE"))
        val r = src("AgentRunner.kt")
        assertTrue(r.contains("fun busyGoal()") && r.contains("CutIn.sameNote(sameOf)"))
        // पुराना "X भी" वाला रास्ता वैसा ही
        assertTrue(r.contains("if (prev == null) job?.cancel()"))
    }
}
