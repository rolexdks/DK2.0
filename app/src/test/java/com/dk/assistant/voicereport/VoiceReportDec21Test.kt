package com.dk.assistant.voicereport

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 21 दिसंबर 2026 (मालिक): आवाज़ बातचीत की रिपोर्ट -> "रिपोर्ट भेजें" -> सीधे GitHub issue */
class VoiceReportDec21Test {
    private var now = 1_000_000L
    private fun rec() = VoiceReportCore.Recorder { now }
    private val okNet = VoiceReportCore.Net("WiFi", "FAST", 20_000, true)

    private fun session(latencies: List<Long>, counters: Map<String, Long> = emptyMap(), net: VoiceReportCore.Net = okNet,
                        failed: Boolean = false, drops: List<Pair<Int, Boolean>> = emptyList()): VoiceReportCore.Session {
        val r = rec(); r.begin()
        latencies.forEachIndexed { i, ms -> now += 5_000; r.latency(ms, "upload 100ms • सबसे बड़ा हिस्सा: server सोचना"); r.turn("बात $i", "जवाब $i") }
        drops.forEach { (code, seamless) -> r.drop(code, "x", seamless) }
        now += 1_000
        return r.end(if (failed) "धीमा नेट" else "stop", failed, counters, net, "stats")!!
    }

    @Test fun recorderPairsLatencyWithTurn() {
        val r = rec(); r.begin()
        r.latency(1200, "a"); r.latency(9999, "दूसरी बार नहीं")   // पहली आवाज़ ही गिनती
        r.turn("आज मौसम", "धूप है")
        r.turn("सुना", "")                                      // बिना आवाज़ वाली बारी = देरी -1
        val s = r.end("stop", false, emptyMap(), okNet, "")!!
        assertEquals(2, s.turns.size)
        assertEquals(1200L, s.turns[0].latencyMs)
        assertEquals("आज मौसम", s.turns[0].heard)
        assertEquals(-1L, s.turns[1].latencyMs)
        assertEquals(1200L, s.avgLatencyMs)
        assertEquals(null, r.end("again", false, emptyMap(), okNet, ""))   // एक बार ही
    }

    @Test fun nothingBeforeBegin() {
        val r = rec()
        r.turn("x", "y"); r.latency(5, "")
        assertEquals(null, r.end("stop", false, emptyMap(), okNet, ""))
    }

    @Test fun fastTalkNoProblem() {
        val s = session(listOf(900, 1100, 1300))
        val p = VoiceReportCore.problems(s)
        assertTrue(p.isEmpty())
        assertEquals(VoiceReportCore.Ask.QUIET, VoiceReportCore.ask(s, p))
    }

    @Test fun slowReplyBlamesNetworkWhenSlow() {
        val s = session(listOf(3000, 5200), net = VoiceReportCore.Net("मोबाइल डेटा", "SLOW", 350, true))
        val p = VoiceReportCore.problems(s).first { it.key == "slow" }
        assertTrue(p.cause, p.cause.contains("नेटवर्क धीमा"))
        assertTrue(p.cause.contains("350 kbps"))
        assertEquals(VoiceReportCore.Ask.PROBLEM, VoiceReportCore.ask(s))
    }

    @Test fun slowReplyOnGoodNetBlamesBiggestPart() {
        val p = VoiceReportCore.problems(session(listOf(4500))).first { it.key == "slow" }
        assertTrue(p.cause, p.cause.contains("server सोचना"))
    }

    @Test fun realDropIsProblemSeamlessIsNot() {
        val hard = VoiceReportCore.problems(session(listOf(800), drops = listOf(1011 to false)))
        assertTrue(hard.any { it.key == "drop" && it.serious && it.cause.contains("1011") })
        val soft = session(listOf(800), drops = listOf(1000 to true))
        val ps = VoiceReportCore.problems(soft)
        assertTrue(ps.any { it.key == "switch" && !it.serious })
        assertEquals(VoiceReportCore.Ask.QUIET, VoiceReportCore.ask(soft, ps))
    }

    @Test fun unheardStallMicFailDetected() {
        val s = session(listOf(800), counters = mapOf("unheard" to 2, "genStalls" to 1, "readErr" to 3, "noReplyTurns" to 1), failed = true)
        val keys = VoiceReportCore.problems(s).map { it.key }
        for (k in listOf("unheard", "stall", "mic", "noreply", "fail")) assertTrue(k, keys.contains(k))
    }

    @Test fun closeReasonsInHindi() {
        assertTrue(VoiceReportCore.closeWhy(1011, "").contains("Google server"))
        assertTrue(VoiceReportCore.closeWhy(1000, "RESOURCE_EXHAUSTED quota").contains("लिमिट"))
        assertTrue(VoiceReportCore.closeWhy(1006, "").contains("नेटवर्क"))
    }

    @Test fun noTurnNoFailNoAsk() {
        val r = rec(); r.begin()
        assertEquals(VoiceReportCore.Ask.NONE, VoiceReportCore.ask(r.end("stop", false, emptyMap(), okNet, "")!!))
    }

    @Test fun notificationNotFlooded() {
        val P = VoiceReportCore.Ask.PROBLEM
        assertTrue(VoiceReportCore.shouldNotify(P, 3, now, now + 1))             // बात हुई + दिक्कत = हमेशा
        assertFalse(VoiceReportCore.shouldNotify(P, 0, now, now + 60_000))      // बार-बार न जुड़ना = 10 मिनट में एक
        assertTrue(VoiceReportCore.shouldNotify(P, 0, now, now + VoiceReportCore.GAP_NO_TALK_MS))
        assertFalse(VoiceReportCore.shouldNotify(VoiceReportCore.Ask.QUIET, 2, now, now + 1000))
        assertFalse(VoiceReportCore.shouldNotify(VoiceReportCore.Ask.NONE, 2, 0, now))
    }

    @Test fun jsonHidesSpokenTextUnlessTicked() {
        val s = session(listOf(3000))
        val off = VoiceReportCore.toJson(s, listOf("जवाब देर से आया"), "धीमा", false, "9.9", "Phone", "14")
        val t0 = off.getJSONArray("turns").getJSONObject(0)
        assertEquals("1", t0.getString("heard"))
        assertFalse(off.toString().contains("बात 0"))
        assertEquals(false, off.getBoolean("includeText"))
        assertEquals("जवाब देर से आया", off.getJSONArray("userIssues").getString(0))
        val on = VoiceReportCore.toJson(s, emptyList(), "", true, "9.9", "Phone", "14")
        assertEquals("बात 0", on.getJSONArray("turns").getJSONObject(0).getString("heard"))
        assertEquals(3000L, on.getLong("avgLatencyMs"))
        assertTrue(on.getJSONArray("problems").length() > 0)
    }

    @Test fun headlineAndSummary() {
        val bad = session(listOf(5000))
        assertTrue(VoiceReportCore.headline(bad).contains("जवाब देर से"))
        assertTrue(VoiceReportCore.headline(session(listOf(900))).contains("रिपोर्ट भेजें"))
        assertTrue(VoiceReportCore.summary(bad).contains("कारण"))
    }

    private fun src(p: String) = listOf(File("src/main/java/com/dk/assistant/$p"), File("app/src/main/java/com/dk/assistant/$p")).first { it.exists() }.readText()

    @Test fun wiredIntoLive() {
        assertTrue(src("GeminiLive.kt").contains("com.dk.assistant.voicereport.VoiceReport.begin()"))
        assertTrue(src("GeminiLive.kt").contains("com.dk.assistant.voicereport.VoiceReport.drop(code, reason, seamless)"))
        assertTrue(src("GeminiLiveTurn.kt").contains("com.dk.assistant.voicereport.VoiceReport.turn(u, r)"))
        assertTrue(src("GeminiLivePlayer.kt").contains("com.dk.assistant.voicereport.VoiceReport.latency(lastLatency, lastBreakdown)"))
        assertTrue(src("DKAccessibilityService.kt").contains("com.dk.assistant.voicereport.VoiceReport.end(this@DKAccessibilityService, endWhy, failed, gemLive.reportCounters(), GeminiLive.stats)"))
        assertTrue(src("backend/BackendApi.kt").contains("postJson(c, \"/voice/report\", o)"))
        // GitHub token ऐप में कभी नहीं - सिर्फ़ सर्वर पर
        val act = src("voicereport/VoiceReportActivity.kt") + src("voicereport/VoiceReport.kt")
        assertFalse(act.contains("api.github.com"))
        assertFalse(act.contains("ghp_"))
    }
}
