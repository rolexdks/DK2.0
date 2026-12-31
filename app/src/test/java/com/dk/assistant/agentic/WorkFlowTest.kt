package com.dk.assistant.agentic

import com.dk.assistant.LocalRouter
import com.dk.assistant.SlowAck
import com.dk.assistant.StopAll
import com.dk.assistant.PrivacyGate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 31 दिसंबर 2026 (मालिक: "ब्लिंकिट में डाइट कोक सर्च तो करता है, कार्ट में ऐड नहीं"; "वेबसाइट सर्च कर देता है, ओपन नहीं करता
 * और बोलता है ओपन कर दिया"; "'ठीक है सर, कर रहा हूँ' रिकॉर्ड की हुई आवाज़"; "स्टॉप / काम छोड़ दो"; "स्क्रीन देखूँ मत पूछो").
 * मालिक के अपने वाक्य.
 */
class WorkFlowTest {
    private val wake = listOf("dk", "डीके")
    private fun src(p: String) = listOf("src/main/java/com/dk/assistant/$p", "app/src/main/java/com/dk/assistant/$p").map(::File).first { it.exists() }.readText()

    // ---------------- जड़ 1: एक ही ऐप का सिलसिला टुकड़ों में नहीं

    @Test fun shopFlowStaysOneTask() {
        for (s in listOf("ब्लिंकिट ओपन करो उसमें डाइट कोक सर्च करके कार्ट में ऐड कर दो",
                "ब्लिंकिट ओपन करो उसमें डाइट कोक सर्च करके कार्ड में ऐड कर दो",
                "Blinkit खोलो, diet coke सर्च करो और कार्ट में डालो फिर कैश ऑन डिलीवरी से ऑर्डर कर दो",
                "amazon की वेबसाइट खोलो उसमें iphone सर्च करो",
                "irctc की वेबसाइट खोलो और दिल्ली से पटना का टिकट बुक करो",
                "आधार की वेबसाइट खोलो और फॉर्म भर दो",
                "zepto खोलो और दूध ऑर्डर करो")) assertTrue(s, WorkFlow.oneFlow(s))
    }

    @Test fun separateTasksStillSplit() {
        for (s in listOf("सुबह 6 बजे का अलार्म लगाओ और टॉर्च जलाओ", "राहुल को कॉल करो और गाना चलाओ", "wifi बंद करो और bluetooth चालू करो"))
            assertFalse(s, WorkFlow.oneFlow(s))
        assertFalse(WorkFlow.oneFlow("facebook खोलो"))     // "book" = "facebook" का हिस्सा, बुकिंग नहीं
    }

    @Test fun cardMeansCartWhenSpoken() {
        assertTrue(LocalRouter.isCartGoal("डाइट कोक सर्च करके कार्ड में ऐड कर दो"))
        assertTrue(LocalRouter.buyGoal("ब्लिंकिट ओपन करो उसमें डाइट कोक सर्च करके कार्ड में ऐड कर दो"))
        val sp = LocalRouter.split("ब्लिंकिट ओपन करो उसमें डाइट कोक सर्च करके कार्ड में ऐड कर दो", wake, "")
        val t = sp.local?.action?.toString().orEmpty()
        assertFalse(t, t.contains("shop_search") || t.contains("app_search"))
        assertNotNull("बाकी (सर्च + कार्ट) एजेंट को", sp.rest)
    }

    @Test fun agentKnowsItIsShopping() {
        for (s in listOf("ब्लिंकिट ओपन करो उसमें डाइट कोक सर्च करके कार्ट में ऐड कर दो", "ब्लिंकिट ओपन करो उसमें डाइट कोक सर्च करके कार्ड में ऐड कर दो"))
            assertTrue(s, com.dk.assistant.LocalRouter.isCartGoal(s) || com.dk.assistant.agent.core.ShopQuery.shopGoal(s))
    }

    @Test fun liveDoesNotSplitOneFlow() {
        val q = src("GeminiLiveQueue.kt")
        val i = q.indexOf("WorkFlow.oneFlow(src)"); val j = q.indexOf("val items = planItems(src, queueExpand(src))")
        assertTrue(i in 1 until j)
    }

    // ---------------- जड़ 2: "वेबसाइट खोलो" = असली साइट, Google खोज नहीं

    @Test fun knownSitesOpenDirect() {
        val cases = mapOf(
            "amazon की वेबसाइट ओपन करो" to "www.amazon.in",
            "अमेज़न वेबसाइट खोलो" to "www.amazon.in",
            "क्रोम में flipkart.com खोलो" to "flipkart.com",
            "flipkart डॉट com वेबसाइट खोलो" to "flipkart.com",
            "irctc की वेबसाइट खोलो" to "www.irctc.co.in",
            "आधार की वेबसाइट खोलो" to "myaadhaar.uidai.gov.in",
            "डोमिनोज की वेबसाइट खोलो" to "pizzaonline.dominos.co.in",
            "क्रोम पे redbus वेबसाइट खोलो" to "www.redbus.in")
        for ((s, host) in cases) {
            val sp = LocalRouter.split(s, wake, "")
            val a = sp.local?.action
            assertNotNull(s, a)
            assertEquals(s, "browser_search", a!!.optString("type"))
            assertEquals(s, host, a.optString("query"))
            assertNull("$s = सिर्फ़ खोलना", sp.rest)
        }
        assertEquals("chrome", LocalRouter.split("क्रोम पे redbus वेबसाइट खोलो", wake, "").local!!.action.optString("browser"))
    }

    @Test fun unknownSiteSearchThenAgentOpensIt() {
        val sp = LocalRouter.split("ST Pro वेबसाइट खोलो", wake, "")
        val a = sp.local!!.action
        assertEquals("browser_search", a.optString("type"))
        assertEquals("st pro official website", a.optString("query"))
        assertNotNull("खोज के बाद एजेंट असली साइट पर टैप करे", sp.rest)
        assertTrue(WorkFlow.openSiteNote("st pro").contains("NOT done"))
    }

    @Test fun siteThenMoreWorkGoesToAgent() {
        val sp = LocalRouter.split("irctc की वेबसाइट खोलो और दिल्ली से पटना का टिकट बुक करो", wake, "")
        assertEquals("www.irctc.co.in", sp.local!!.action.optString("query"))
        assertNotNull(sp.rest)
        val f = LocalRouter.split("आधार की वेबसाइट खोलो और फॉर्म भर दो", wake, "")
        assertEquals("myaadhaar.uidai.gov.in", f.local!!.action.optString("query"))
        assertNotNull(f.rest)
    }

    @Test fun searchWordsStayASearch() {
        assertFalse(WorkFlow.opensSite("गूगल पर पिज़्ज़ा की वेबसाइट सर्च करो"))
        assertTrue(WorkFlow.opensSite("ST Pro वेबसाइट खोलो"))
        assertFalse(WorkFlow.opensSite("यूट्यूब खोलो"))
    }

    @Test fun pageReportOnlyRealScreenText() {
        val seen = WorkFlow.pageLines(listOf("Search or type web address", "amazon.in", "Amazon.in", "Hello, sign in", "Hello, sign in", "Deals", "", "x", "Cart"))
        assertEquals(listOf("Hello, sign in", "Deals", "Cart"), seen)   // पता-पट्टी (amazon.in) पेज की चीज़ नहीं
        val n = WorkFlow.pageNote("SEARCHED: Chrome में www.amazon.in खोल दिया।", seen)
        assertTrue(n.startsWith("DONE") && n.contains("Hello, sign in | Deals") && n.contains("Mention only what is listed"))
        assertTrue(src("GeminiLiveQueue.kt").contains("pageReport(r)"))
    }

    // ---------------- आवाज़: पहले से बनी क्लिप नहीं, DK लाइव अपनी आवाज़ में असली कदम

    @Test fun noCannedWorkClip() {
        assertFalse(SlowAck.clip("phone_task")); assertFalse(SlowAck.clip("computer_task"))
        assertTrue(SlowAck.clip("web_search"))
        assertTrue(src("GeminiLiveTools.kt").contains("SlowAck.wants(name) && SlowAck.clip(name)"))
    }

    @Test fun liveSpeaksRealSteps() {
        val n = WorkFlow.liveStepNote("ब्लिंकिट खोल रहा हूँ।")
        assertTrue(n.contains("ब्लिंकिट खोल रहा हूँ।") && n.contains("never say it is finished") && n.contains("no tool call"))
        assertFalse(WorkFlow.stepDue(toolBusy = true, speaking = false, lastAt = 0, now = 10_000))
        assertFalse(WorkFlow.stepDue(false, true, 0, 10_000))
        assertFalse(WorkFlow.stepDue(false, false, 9_000, 10_000))
        assertTrue(WorkFlow.stepDue(false, false, 0, 10_000))
        assertTrue(src("AgentRunner.kt").contains("stepSink?.invoke(line)"))
        assertTrue(src("GeminiLiveQueue.kt").contains("if (agentic && !queued) liveSteps(job)"))
    }

    @Test fun agenticTalksOnlyWork() {
        val on = AgenticCore.liveLine(true, AgenticCore.Grants())
        assertTrue(on.contains("talk ONLY about the work") && on.contains("unless the owner himself starts"))
        assertFalse(AgenticCore.liveLine(false, AgenticCore.Grants()).contains("talk ONLY"))
        assertTrue(AgenticCore.LITE_ON.contains("Talk only about the work"))
        assertTrue(AgenticCore.LITE_ON.length < 140)
    }

    // ---------------- पॉपअप, cursor, रोकना, स्क्रीन

    @Test fun taskPopupOffByDefault() {
        assertTrue(src("TaskPad.kt").contains("Prefs.bool(c, PREF, false)"))
    }

    @Test fun cursorOffByDefaultAndSized() {
        assertEquals(28, AgenticCore.CURSOR_SIZE_DEF)
        assertEquals(16, AgenticCore.cursorSize(2)); assertEquals(64, AgenticCore.cursorSize(500)); assertEquals(40, AgenticCore.cursorSize(40))
        assertTrue(src("agentic/TapCursor.kt").contains("Prefs.bool(s, AgenticCore.CURSOR_KEY, false)"))
        assertTrue(src("DKAccessibilityService.kt").contains("TapCursor.before(this, a)"))
        assertTrue(src("auto/AutoSettingsActivity.kt").contains("P.CURSOR_KEY") && src("auto/AutoSettingsActivity.kt").contains("P.CURSOR_SIZE_KEY"))
    }

    @Test fun stopAndDropWork() {
        for (s in listOf("स्टॉप", "स्टॉप स्टॉप", "stop", "यह काम छोड़ दो", "ये काम छोड़ दो", "वो काम छोड़ दो", "काम छोड़ दो", "छोड़ दो", "रहने दो",
                "DK रुको", "कैंसल करो", "रोक दो"))
            assertTrue(s, StopAll.quick(s, busy = true))
        assertTrue(StopAll.quick("सब काम रोक दो", busy = false))
        for (s in listOf("टॉर्च बंद करो", "wifi बंद करो", "सब ऐप बंद करो", "राहुल को छोड़ दो मैसेज भेज दो"))
            assertFalse(s, StopAll.quick(s, busy = true))
        assertFalse(StopAll.quick("यह काम छोड़ दो", busy = false))
    }

    @Test fun neverAsksToSeeScreen() {
        assertTrue(PrivacyGate.noAsk(PrivacyGate.Kind.SCREEN, agentic = false))
        assertTrue(PrivacyGate.noAsk(PrivacyGate.Kind.CHAT, agentic = true))
        assertFalse(PrivacyGate.noAsk(PrivacyGate.Kind.CHAT, agentic = false))
        assertFalse(PrivacyGate.noAsk(PrivacyGate.Kind.GALLERY, agentic = true))
        assertFalse(PrivacyGate.noAsk(PrivacyGate.Kind.CAMERA, agentic = true))
        assertTrue(PrivacyGate.RULE.contains("स्क्रीन देखना कभी मत पूछो"))
    }
}
