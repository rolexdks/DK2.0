package com.dk.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 21 दिसंबर 2026 (मालिक): "YouTube, Facebook या Instagram - सिर्फ़ शॉर्ट्स / रील गिनी जाएगी, बाकी कोई नहीं. ऐप का नाम लिखा
 * नहीं; जिस ऐप में जाओ उसी की आज की गिनती (10 के बाद 11 से). बस छोटा सा 🧠 और उसके आगे गिनती. Island बंद = पारदर्शी, कोई
 * काला पीछे नहीं; Island चालू = Island में."
 */
class ReelBrainDec21Test {
    private fun src(p: String) = listOf(File("src/main/java/com/dk/assistant/$p"), File("app/src/main/java/com/dk/assistant/$p")).first { it.exists() }.readText()

    @Test fun pillIsOnlyBrainAndCount() {
        assertEquals("🧠", ReelRules.BRAIN)
        assertEquals("🧠 10", ReelRules.brainPill(10))
        assertEquals("🧠 11", ReelRules.brainPill(11))
        assertFalse(ReelRules.brainPill(3).contains("रील") || ReelRules.brainPill(3).contains("YouTube") || ReelRules.brainPill(3).contains("आज"))
        assertEquals("12", IslandCore.reelShort("🧠 12"))
        assertEquals("YouTube: लिमिट पूरी", IslandCore.reelShort("YouTube: लिमिट पूरी"))
    }

    @Test fun onlyShortsCounted_perAppToday() {
        val w = src("ReelWatch.kt")
        assertTrue(w.contains("val inReel = ReelRules.reelMode(app, nodes)"))
        assertFalse(w.contains("ReelRules.watchMode(app, nodes)"))
        assertTrue(w.contains("val counted = counters[app]!!.feed(inReel, sig, now())"))
        assertTrue(w.contains("val n = ReelStore.count(c, app); val lim = ReelStore.limit(c, app)"))
        assertFalse(w.contains("ReelRules.todayExtra("))
    }

    @Test fun transparentWhenIslandOff_insideIslandWhenOn() {
        val w = src("ReelWatch.kt")
        assertTrue(w.contains("if (DKIsland.takesReel(svc)) { removePill(); DKIsland.reel(text, warn); return@post }"))
        assertTrue(w.contains("setColor(if (brain) 0x00000000 else 0xE6B3261E.toInt())"))
        assertFalse(w.contains("setStroke(px(1f), 0xFF5B8CFF.toInt())"))
        val i = src("DKIsland.kt")
        assertTrue(i.contains("IslandCore.Kind.REEL -> dot(s, ReelRules.BRAIN,"))
        assertFalse(i.contains("\"🎬\""))
    }
}
