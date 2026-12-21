package com.dk.assistant.voicereport

import com.dk.assistant.LiveOpenRule
import com.dk.assistant.LiveVolumeRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 21 दिसंबर 2026 (मालिक): कॉल-कट पर फ़ीडबैक पॉप-अप सच में आए (सिर्फ़ असली दिक्कत पर, नेटवर्क वाली नहीं), #721 जैसी
 * पुरानी गिनती वाली झूठी रिपोर्ट नहीं, ऐप खोलते ही Live अपने-आप नहीं, Live के बाद आवाज़ पहले जितनी.
 */
class VoiceFeedbackRealIssueDec21Test {
    private fun src(p: String) = listOf(File("src/main/$p"), File("app/src/main/$p")).first { it.exists() }.readText()
    private fun kt(p: String) = src("java/com/dk/assistant/$p")

    private fun session(net: VoiceReportCore.Net = VoiceReportCore.Net("WiFi", "FAST", 40_000, true), counters: Map<String, Long> = emptyMap(),
                        turns: Int = 2, latency: Long = 900L) = VoiceReportCore.Session(
        0L, 60_000L, "user", false, "Live", "m",
        List(turns) { VoiceReportCore.Turn("सवाल", "जवाब", latency, "", 1L) }, emptyList(), emptyList(), counters, net, "")

    @Test fun countersOnlyThisSession() {
        val now = mapOf("genStalls" to 3L, "unheard" to 1L, "lastLatency" to 1711L, "ctxTokens" to 500L)
        val base = mapOf("genStalls" to 3L, "unheard" to 0L, "lastLatency" to 900L, "ctxTokens" to 100L)
        val d = VoiceReportCore.sinceStart(now, base)
        assertEquals(0L, d["genStalls"]); assertEquals(1L, d["unheard"])
        assertEquals(1711L, d["lastLatency"]); assertEquals(500L, d["ctxTokens"])   // अभी की हालत - घटाना नहीं
        assertEquals(2L, VoiceReportCore.sinceStart(mapOf("x" to 2L), emptyMap())["x"])
    }

    @Test fun issue721WouldNotRepeat() {
        // #721: 0 बारी, पिछली बातचीत का genStalls=1 -> अब शुरुआत की गिनती घटी = कोई दिक्कत नहीं
        val s = session(counters = VoiceReportCore.sinceStart(mapOf("genStalls" to 1L), mapOf("genStalls" to 1L)), turns = 0)
        assertFalse(VoiceReportCore.realIssue(s))
    }

    @Test fun okTalkNoOffer() = assertFalse(VoiceReportCore.realIssue(session()))

    @Test fun realProblemOffers() {
        assertTrue(VoiceReportCore.realIssue(session(latency = 6_000L)))                     // नेटवर्क ठीक, जवाब देर से
        assertTrue(VoiceReportCore.realIssue(session(counters = mapOf("unheard" to 2L))))   // बात नहीं सुनी
    }

    @Test fun networkOnlyNoOffer() {
        val slowNet = VoiceReportCore.Net("मोबाइल डेटा", "SLOW", 300, true)
        assertFalse(VoiceReportCore.realIssue(session(net = slowNet, latency = 6_000L)))
        assertFalse(VoiceReportCore.realIssue(session(net = VoiceReportCore.Net("कोई नेटवर्क नहीं", "", -1, false), counters = mapOf("noReplyTurns" to 1L))))
    }

    @Test fun wiredInCode() {
        val svc = kt("DKAccessibilityService.kt")
        val stop = svc.substring(svc.indexOf("fun stopLive("), svc.indexOf("loopJob?.cancel(); loopJob = null", svc.indexOf("fun stopLive(")))
        assertTrue(stop.contains("VoiceReport.end(this, \"आपने बंद किया (\$why)\""))   // कॉल-कट = loop रद्द होने से पहले रिपोर्ट
        assertTrue(stop.contains("LiveVolume.end(this)"))
        assertTrue(svc.contains("LiveVolume.start(this@DKAccessibilityService)"))
        assertTrue(svc.contains("if (!DKState.live) LiveVolume.end(this@DKAccessibilityService)"))
        assertTrue(kt("voicereport/VoiceReport.kt").contains("if (!VoiceReportCore.realIssue(s, found))"))
        val live = kt("GeminiLive.kt")
        assertTrue(live.contains("reportBase = rawCounters()") && live.contains("VoiceReportCore.sinceStart(rawCounters(), reportBase)"))
    }

    @Test fun appOpenNeverAutoStarts() {
        assertTrue(LiveOpenRule.noAutoStart(false)); assertFalse(LiveOpenRule.noAutoStart(true))
        val svc = kt("DKAccessibilityService.kt")
        val open = svc.substring(svc.indexOf("fun appOpened()"), svc.indexOf("DKLog.d(\"ऐप खुला - DK लाइव तुरंत चालू\")"))
        assertTrue(open.contains("if (LiveOpenRule.noAutoStart(DKState.live))"))
        val friend = svc.substring(svc.indexOf("fun friendOpen()"), svc.indexOf("greeting = true", svc.indexOf("fun friendOpen()")))
        assertTrue(friend.contains("if (LiveOpenRule.noAutoStart(DKState.live)) return"))
    }

    @Test fun volumeBackAsBeforeCallNeverLower() {
        assertEquals(10, LiveVolumeRule.restoreMusic(10, 4))     // Live में कम हुआ (यूज़र / फ़ोन) = बंद होते ही पहले जितना
        assertEquals(10, LiveVolumeRule.restoreMusic(10, 14))
        assertNull(LiveVolumeRule.restoreMusic(10, 10)); assertNull(LiveVolumeRule.restoreMusic(-1, 3))
        assertEquals(5, LiveVolumeRule.keepCall(5, 2)); assertNull(LiveVolumeRule.keepCall(5, 7))   // कॉल: कभी कम नहीं
        assertEquals(10, LiveVolumeRule.undoDrop(10, 3, userAsked = false))
        assertNull(LiveVolumeRule.undoDrop(10, 3, userAsked = true)); assertNull(LiveVolumeRule.undoDrop(10, 12, false))
    }
}
