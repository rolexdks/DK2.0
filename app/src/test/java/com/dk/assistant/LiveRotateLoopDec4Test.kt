package com.dk.assistant

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 4 दिसंबर 2026 (मालिक का लॉग: "पूछता हूँ तो जवाब की जगह कुछ और बोलती है; 'ठीक है बताओ' कहा तो वही बात फिर से"):
 * dk_agent वाली बारी की गिनती 15,720 को आधा करके 7,860 = "स्थिर हिस्सा" सेव हुआ -> हर बारी पर सत्र चुपचाप नया (सिर्फ़ 2 संदेश,
 * "already over" लिखे) -> DK को पिछली बात पता नहीं.
 */
class LiveRotateLoopDec4Test {
    private fun src(name: String): String = listOf(File("src/main/java/com/dk/assistant/$name"), File("app/src/main/java/com/dk/assistant/$name"))
        .first { it.exists() }.readText()

    @Test fun toolTurnNotHalvedBelowFixed() {
        // लॉग: स्थिर ~15,342, tool वाली बारी 15,720 (जोड़ी नहीं) = 15,720 ही, 7,860 नहीं
        assertEquals(15_720L, HistoryOnDemand.oneGeneration(15_720L, 1, 15_342L))
        // सच में जोड़ी (35k) = पहले जैसा भाग
        assertEquals(17_645L, HistoryOnDemand.oneGeneration(35_291L, 1, 15_342L))
        assertEquals(17_949L, HistoryOnDemand.oneGeneration(17_949L, 0, 15_342L))
        assertEquals(HistoryOnDemand.perGeneration(36_000L, 2), HistoryOnDemand.oneGeneration(36_000L, 2, 0L))
        // उसी गिनती पर अब हर बारी पर सत्र नया नहीं
        assertFalse(HistoryOnDemand.rotateDue(HistoryOnDemand.Method.B_ROTATE, 16_160L, 1, 15_342L))
        assertTrue(HistoryOnDemand.rotateDue(HistoryOnDemand.Method.B_ROTATE, 16_160L, 1, 7_860L))   // पुरानी गलती यही थी
    }

    @Test fun badSavedFixedIgnored() {
        assertFalse(HistoryOnDemand.plausibleFixed(7_860L, 16_031L))
        assertTrue(HistoryOnDemand.plausibleFixed(15_342L, 16_054L))
        assertFalse(HistoryOnDemand.plausibleFixed(0L, 16_054L))
        assertTrue(HistoryOnDemand.plausibleFixed(9_000L, 0L))
        assertTrue(src("GeminiLiveSetup.kt").contains("Prefs.liveFixedTokens(svc, m).takeIf { HistoryOnDemand.plausibleFixed(it, guess) } ?: 0L"))
        val h = src("GeminiLiveHistory.kt")
        assertTrue(h.contains("turnsSinceFresh <= 1 && rounds == 0"))
        assertTrue(h.contains("HistoryOnDemand.oneGeneration(raw, rounds, histFixed)"))
    }

    @Test fun silentRotationContinuesTheTalk() {
        val now = 1_000_000_000L
        val talk = listOf(HistoryOnDemand.Turn("u", "आज की खबर बताओ", now - 20_000), HistoryOnDemand.Turn("d", "क्या मैं आज की बड़ी खबरें बताऊँ?", now - 10_000))
        val c = HistoryOnDemand.tail(talk, now, continuing = true)
        assertTrue(c.contains("CONVERSATION SO FAR") && c.contains("now do what you just offered") && c.contains("never repeat your last line"))
        assertTrue(c.contains("DK: क्या मैं आज की बड़ी खबरें बताऊँ?"))
        assertFalse(c.contains("already over"))
        // नेट टूटकर जुड़ना / नया खोलना = पहले जैसा "already over"
        assertTrue(HistoryOnDemand.tail(talk, now).contains("already over"))
        assertEquals("", HistoryOnDemand.tail(emptyList(), now, continuing = true))
        assertTrue(src("GeminiLiveSetup.kt").contains("HistoryOnDemand.HISTORY_TAIL, reopened, continuing = freshRotate)"))
    }
}
