package com.dk.assistant

import com.dk.assistant.voicereport.VoiceReportCore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 24 दिसंबर 2026 (issue #747): connection बदलते समय tool का नतीजा न खोए + रिपोर्ट में असली वजह */
class LiveToolCarryDec24Test {
    private fun src(p: String): String =
        listOf("src/main/java/com/dk/assistant/$p", "app/src/main/java/com/dk/assistant/$p").map { File(it) }.first { it.exists() }.readText()

    @Test fun waitsForNewConnection() {
        assertEquals(0L, LiveToolCarry.waitMs(true))
        assertTrue(LiveToolCarry.waitMs(false) >= 10_000L)
        assertTrue(LiveToolCarry.carry("web_search", true))
        assertFalse(LiveToolCarry.carry("web_search", false))
        assertFalse(LiveToolCarry.carry("remember_fact", true))
        assertFalse(LiveToolCarry.carry("task_status", true))
        assertTrue(LiveToolCarry.note("web_search", "आज की ख़बर").contains("आज की ख़बर"))
    }

    @Test fun resultNoLongerDroppedWhenNotReady() {
        val t = src("GeminiLiveTools.kt")
        assertTrue(t.contains("LiveToolCarry.waitMs(ready && ws != null)"))
        assertTrue(t.contains("LiveToolCarry.note(name, result)"))
        assertTrue(t.contains("VoiceReport.event(\"tool \$name \${took / 100 / 10.0}s लगा\")"))
    }

    @Test fun selfSwitchNotCalledGoogleGoAway() {
        assertEquals("goAway", LiveToolCarry.selfReason(true, "session अटका"))
        val r = LiveToolCarry.selfReason(false, "session अटका")
        assertTrue(r.startsWith(LiveToolCarry.SELF))
        val why = VoiceReportCore.closeWhy(1000, r, 77_000L)
        assertTrue(why, why.contains("session अटका") && why.contains("Google ने नहीं काटा"))
        assertFalse(why.contains("goAway"))
        assertTrue(VoiceReportCore.closeWhy(1000, "goAway", 77_000L).contains("77s"))
        assertTrue(LiveToolCarry.selfReason(false, null).contains("connection बदला"))
        assertTrue(src("GeminiLive.kt").contains("LiveToolCarry.selfReason(goAwayAt >= upAt && goAwayAt > 0L, recoverWhy)"))
    }
}
