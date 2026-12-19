package com.dk.assistant.web

import com.dk.assistant.agent.web.WebCore
import com.dk.assistant.plus.FeatureFlags
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.net.URLEncoder

/** 19 दिसंबर 2026: वेबसाइट एजेंट (लॉग-इन, DOM / JS, Vision, URL पर नज़र, 10 कदम) */
class WebCoreTest {
    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
    private fun src(n: String) = listOf(File("src/main/java/com/dk/assistant/$n"), File("app/src/main/java/com/dk/assistant/$n")).first { it.exists() }.readText()

    @Test fun hosts() {
        assertEquals("autodraft.ai", WebCore.host("https://www.AutoDraft.ai/login?x=1"))
        assertEquals("app.site.com", WebCore.host("app.site.com"))
        assertNull(WebCore.host("AutoDraft AI"))
        assertNull(WebCore.host(""))
        assertEquals("site.com", WebCore.matchHost("accounts.site.com", listOf("other.in", "site.com")))
        assertNull(WebCore.matchHost("evil-site.com", listOf("site.com")))
        assertEquals("autodraft.ai", WebCore.nameHit("AutoDraft AI पर लॉग-इन करो", listOf("autodraft.ai")))
    }

    @Test fun whenWebAgent() {
        val saved = listOf("autodraft.ai")
        assertTrue(WebCore.wants("AutoDraft AI पर लॉग-इन करके नया ड्राफ्ट बनाओ", saved))
        assertTrue(WebCore.wants("elevenlabs.io pe login karo", emptyList()))
        assertTrue(WebCore.wants("irctc वेबसाइट पर फ़ॉर्म भरो", emptyList()))
        assertFalse(WebCore.wants("Chrome pe ElevenLabs kholo", emptyList()))       // सिर्फ़ खोलना = सीधे ब्राउज़र
        assertFalse(WebCore.wants("Instagram में लॉग-इन करो", emptyList()))          // ऐप का काम
        assertFalse(WebCore.wants("आज मौसम कैसा है", saved))
    }

    @Test fun startUrl() {
        assertEquals("https://elevenlabs.io", WebCore.startUrl("elevenlabs.io pe login karo", { null }, emptyList(), ::enc))
        assertEquals("https://app.autodraft.ai/login", WebCore.startUrl("AutoDraft AI पर लॉग-इन करो", { "https://app.autodraft.ai/login" }, listOf("autodraft.ai"), ::enc))
        assertTrue(WebCore.startUrl("irctc वेबसाइट पर फ़ॉर्म भरो", { null }, emptyList(), ::enc).startsWith("https://www.google.com/search?q="))
    }

    @Test fun urlMonitoring() {
        assertTrue(WebCore.urlChanged("https://a.com/login", "https://a.com/home"))
        assertFalse(WebCore.urlChanged("https://a.com/home/", "https://a.com/home#top"))
        assertFalse(WebCore.urlChanged("https://a.com", ""))
        val s = WebCore.Step(WebCore.Act.CLICK, n = 4)
        assertTrue(WebCore.historyLine(1, s, "dom", "clicked: Log in", "https://a.com/login", "https://a.com/home").contains("URL changed"))
        assertTrue(WebCore.historyLine(1, s, "dom", "clicked", "https://a.com", "https://a.com").contains("same URL"))
    }

    @Test fun parseSteps() {
        val s = WebCore.parse("```json\n{\"action\":\"CLICK\",\"n\":7,\"status_hindi\":\"लॉग-इन बटन दबा रहा हूँ\"}\n```")!!
        assertEquals(WebCore.Act.CLICK, s.act)
        assertEquals(7, s.n)
        assertEquals(WebCore.Act.NEED_VISION, WebCore.parse("{\"action\":\"NEED_VISION\",\"text\":\"Generate\"}")!!.act)
        val v = WebCore.parse("{\"action\":\"CLICK\",\"x\":500,\"y\":900}")!!
        assertTrue(v.hasPoint)
        assertFalse(WebCore.parse("{\"action\":\"CLICK\",\"x\":1500,\"y\":900}")!!.hasPoint)
        assertNull(WebCore.parse("ok"))
        assertNull(WebCore.parse("{\"action\":\"FLY\"}"))
        assertEquals(10, WebCore.MAX_STEPS)
    }

    @Test fun javascriptSafety() {
        // password सिर्फ़ JS के अंदर, ठीक से quote (पेज का कोड तोड़ नहीं सकता)
        val js = WebCore.fillJs("me@x.com", "a'b\"c</script>", true)
        assertTrue(js.contains("\"a'b\\\"c<\\/script>\""))
        assertTrue(WebCore.pointJs(500, 250, null, peek = true).contains("x*innerWidth/1000"))
        assertTrue(WebCore.pointJs(500, 250, "hi", peek = false).contains("password|otp|cvv"))
        assertTrue(WebCore.HOOK_JS.contains("DKBridge") && WebCore.HOOK_JS.contains("pushState"))
        assertFalse(WebCore.jsOk("ERROR: x"))
        assertTrue(WebCore.jsOk("clicked: Login"))
        val st = WebCore.parseLoginState("{\"pw\":true,\"user\":true,\"err\":false}")
        assertTrue(st.form && st.pw && !st.err)
        // AI को password कभी नहीं: prompt / इतिहास में LOGIN का text नहीं
        assertFalse(WebCore.historyLine(2, WebCore.Step(WebCore.Act.LOGIN, text = "secret123"), "dom", "ok", "", "").contains("secret123"))
        assertFalse(WebCore.domPrompt("g", "page", emptyList(), true, false).contains("password:"))
    }

    @Test fun wiring() {
        assertEquals("plus_web_agent", FeatureFlags.WEB_AGENT)
        val a = src("agent/web/WebAgent.kt")
        assertTrue(a.contains("WebCore.MAX_STEPS"))
        assertTrue(a.contains("settle("))
        assertTrue(a.contains("vault.allowed("))
        assertTrue(a.contains("BrowserRules.Click.PAY"))
        val b = src("agent/web/WebBridge.kt")
        assertTrue(b.contains("@JavascriptInterface"))
        val v = src("agent/web/WebVault.kt")
        assertTrue(v.contains("KeystoreCodec"))
        assertTrue(src("ComputerBrowser.kt").contains("addJavascriptInterface"))
        val r = src("AgentRunner.kt")
        assertTrue(r.indexOf("if (runWebAgent(goal, note)) return") in 1 until r.indexOf("if (runLayered(goal, note)) return"))
        assertNotNull(FeatureFlags.ALL.firstOrNull { it.key == FeatureFlags.WEB_AGENT })
    }
}
