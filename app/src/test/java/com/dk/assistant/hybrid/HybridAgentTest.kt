package com.dk.assistant.hybrid

import com.dk.assistant.agent.hybrid.HybridCore
import com.dk.assistant.agent.hybrid.IntentRouter
import com.dk.assistant.agent.hybrid.UniversalWeb
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.net.URLEncoder

/** 19 दिसंबर 2026: हाइब्रिड एजेंट (Intent Router, Universal Web, UI tree + Vision core) */
class HybridAgentTest {
    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
    private fun src(n: String) = listOf(File("src/main/java/com/dk/assistant/$n"), File("app/src/main/java/com/dk/assistant/$n")).first { it.exists() }.readText()

    @Test fun router_webAndChat() {
        assertEquals(IntentRouter.Kind.WEB_OR_SEARCH, IntentRouter.classify("Chrome pe ElevenLabs kholo"))
        assertEquals(IntentRouter.Kind.WEB_OR_SEARCH, IntentRouter.classify("elevenlabs.io kholo"))
        assertEquals(IntentRouter.Kind.NORMAL_CHAT, IntentRouter.classify("आज मौसम कैसा है"))
        assertEquals(IntentRouter.Kind.NORMAL_CHAT, IntentRouter.classify(""))
    }

    @Test fun universalWeb_urls_noHardcodedBrowser() {
        assertEquals("ElevenLabs", UniversalWeb.cleanQuery("Chrome pe ElevenLabs kholo"))
        assertEquals("https://www.google.com/search?q=ElevenLabs", UniversalWeb.buildUrl("ElevenLabs", ::enc))
        assertEquals("https://elevenlabs.io", UniversalWeb.buildUrl("elevenlabs.io", ::enc))
        assertEquals("https://x.com/a", UniversalWeb.buildUrl("https://x.com/a", ::enc))
        assertEquals("https://www.google.com/search?q=AutoDraft+AI", UniversalWeb.buildUrl("AutoDraft AI", ::enc))
        assertNull(UniversalWeb.buildUrl("  ", ::enc))
        val s = src("agent/hybrid/UniversalWeb.kt")
        assertFalse(s.contains("setPackage("))
        assertTrue(s.contains("ActivityNotFoundException"))
        assertTrue(s.contains("FLAG_ACTIVITY_NEW_TASK"))
    }

    @Test fun core_parseAndScale() {
        val a = HybridCore.parseAction("```json\n{\"action\":\"CLICK\",\"x\":500,\"y\":250,\"status_hindi\":\"सर्च दबा रहा हूँ\"}\n```")
        assertNotNull(a)
        assertEquals(HybridCore.Act.CLICK, a!!.act)
        val s = HybridCore.scale(a, 1080, 2400)!!
        assertEquals(540, s.x)
        assertEquals(600, s.y)
        assertNull(HybridCore.scale(a.copy(x = 1500), 1080, 2400))
        assertNull(HybridCore.parseAction("कुछ नहीं"))
        assertNull(HybridCore.parseAction("{\"action\":\"FLY\"}"))
        assertEquals(HybridCore.Act.NEED_VISION, HybridCore.parseAction("{\"action\":\"NEED_VISION\"}")!!.act)
        assertEquals("abc", HybridCore.parseAction("{\"action\":\"TYPE\",\"x\":1,\"y\":2,\"text\":\"abc\"}")!!.text)
    }

    @Test fun core_limitsAndSafety() {
        assertEquals(10, HybridCore.MAX_STEPS)
        assertEquals(1200L, HybridCore.SHOT_COOLDOWN_MS)
        assertTrue(HybridCore.SETTLE_MS in 1500L..2000L)
        assertTrue(HybridCore.CURSOR_MS in 300L..400L)
        val g = HybridCore.ShotGate()
        assertEquals(0L, g.waitMs(10_000))
        g.taken(10_000)
        assertEquals(1200L, g.waitMs(10_000))
        assertEquals(200L, g.waitMs(11_000))
        assertEquals(0L, g.waitMs(12_000))
        assertTrue(HybridCore.looksBlack(IntArray(100) { 0xFF000000.toInt() }))
        assertFalse(HybridCore.looksBlack(IntArray(100) { 0xFFFFFFFF.toInt() }))
        assertTrue(HybridCore.payButton("Pay Now"))
        assertTrue(HybridCore.payButton("Place Order"))
        assertFalse(HybridCore.payButton("Add to Cart"))
        val pin = HybridCore.Node("Enter UPI PIN", "", "", "TextView", false, false, false, 10, 10)
        assertTrue(HybridCore.paymentScreen(listOf(pin)))
    }

    @Test fun core_threeTriesThenStop() {
        assertEquals("यह बटन नहीं मिल रहा है, कृपया इसे खुद सेलेक्ट करें।", HybridCore.SAY_NOT_FOUND)
        assertEquals(3, HybridCore.FAIL_MAX)
        val t = HybridCore.Tries()
        val a = HybridCore.Action(HybridCore.Act.CLICK, 100, 200)
        assertFalse(t.record(a, 1, "gesture failed"))
        assertFalse(t.record(a, 2, "ok"))                       // हुआ = गिनती फिर से
        assertEquals(0, t.count)
        assertFalse(t.record(a.copy(x = 400), 3, "gesture failed"))
        assertFalse(t.record(a.copy(x = 600), 4, "no input box"))
        assertTrue(t.record(a.copy(x = 800), 5, "swipe failed"))  // 3 बार नाकाम
        // वही कदम, स्क्रीन नहीं बदली = ऐप जवाब नहीं दे रहा
        val u = HybridCore.Tries()
        val b = HybridCore.Action(HybridCore.Act.CLICK, 300, 300)
        assertFalse(u.record(b, 7, "ok"))
        assertFalse(u.record(b, 7, "ok"))
        assertFalse(u.record(b, 7, "ok"))
        assertTrue(u.record(b, 7, "ok"))
    }

    @Test fun wiring_overlayFlagsAndAgent() {
        val c = src("agent/hybrid/AgentCursor.kt")
        assertTrue(c.contains("FLAG_NOT_TOUCHABLE") && c.contains("FLAG_NOT_FOCUSABLE"))
        assertTrue(c.contains("ValueAnimator"))
        val h = src("agent/hybrid/HybridAgent.kt")
        assertTrue(h.contains("tries.record("))
        assertTrue(h.contains("HybridCore.scale("))
        assertTrue(h.contains("cursor.hide()"))
        val r = src("AgentRunner.kt")
        assertTrue(r.contains("if (runLayered(goal, note)) return"))
        assertTrue(r.contains("const val MAX_STEPS = 20"))
        val m = listOf(File("src/main/AndroidManifest.xml"), File("app/src/main/AndroidManifest.xml")).first { it.exists() }.readText()
        // DK का नियम (IronLock / Rakshak / ReelWeek tests): SYSTEM_ALERT_WINDOW नहीं - cursor Accessibility overlay से
        assertFalse(m.contains("android.permission.SYSTEM_ALERT_WINDOW"))
        assertTrue(src("agent/hybrid/AgentCursor.kt").contains("TYPE_ACCESSIBILITY_OVERLAY"))
        assertTrue(m.contains("android.permission.BIND_ACCESSIBILITY_SERVICE"))
    }
}
