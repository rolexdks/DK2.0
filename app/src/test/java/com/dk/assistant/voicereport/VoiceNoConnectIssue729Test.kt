package com.dk.assistant.voicereport

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 21 दिसंबर 2026 (issue #729): 8.2s, "जुड़ा: नहीं", भेजे 0, गिरे 25 - रिपोर्ट ने "कोई दिक्कत नहीं पकड़ी गई" लिखा था */
class VoiceNoConnectIssue729Test {
    private fun src(p: String) = listOf(File("src/main/$p"), File("app/src/main/$p")).first { it.exists() }.readText()
    private val fast = VoiceReportCore.Net("WiFi", "FAST", 40_000, true)

    private fun session(ms: Long, counters: Map<String, Long>, events: List<String> = emptyList()) = VoiceReportCore.Session(
        0L, ms, "आपने बंद किया (DKAI ✕)", false, "Gemini Live (सीधी आवाज़)", "m", emptyList(), events, emptyList(), counters, fast, "")

    @Test fun issue729NeverConnectedIsProblem() {
        val s = session(8_200, mapOf("sent" to 0L, "dropped" to 25L, "recvAudioKB" to 0L))
        val found = VoiceReportCore.problems(s)
        val p = found.single { it.key == "noconnect" }
        assertTrue(p.title.contains("जुड़ ही नहीं"))
        assertTrue(p.cause.contains("25"))
        assertEquals(VoiceReportCore.Ask.PROBLEM, VoiceReportCore.ask(s, found))
        assertTrue(VoiceReportCore.realIssue(s))
    }

    @Test fun connectedOrTooShortIsNotNoConnect() {
        val ev = listOf(VoiceReportCore.CONNECTED + " (setup का जवाब 900 ms)")
        assertTrue(VoiceReportCore.problems(session(8_200, mapOf("dropped" to 25L), ev)).none { it.key == "noconnect" })
        assertTrue(VoiceReportCore.problems(session(8_200, mapOf("sent" to 40L, "dropped" to 5L))).none { it.key == "noconnect" })
        assertTrue(VoiceReportCore.problems(session(VoiceReportCore.NO_CONNECT_MS - 1, mapOf("dropped" to 5L))).none { it.key == "noconnect" })
        assertFalse(VoiceReportCore.realIssue(session(60_000, emptyMap())))
    }

    @Test fun connectEventAndPerTalkDisplayCountersWired() {
        assertTrue(src("java/com/dk/assistant/GeminiLiveServer.kt").contains("VoiceReportCore.CONNECTED"))
        val live = src("java/com/dk/assistant/GeminiLive.kt")
        val run = live.substring(live.indexOf("suspend fun run(): String"))
        assertTrue(run.indexOf("gatedChunks = 0L; silenceSkipped = 0L") in 0 until run.indexOf("reportBase = rawCounters()"))
    }
}
