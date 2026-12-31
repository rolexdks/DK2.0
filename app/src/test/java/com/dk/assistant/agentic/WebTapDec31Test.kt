package com.dk.assistant.agentic

import com.dk.assistant.FloatChar
import com.dk.assistant.agent.android.WaHereRule
import com.dk.assistant.caption.CaptionCore
import com.dk.assistant.caption.LaptopNote
import com.dk.assistant.caption.StripPlace
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 31 दिसंबर 2026 (मालिक): वेबसाइट पर टैप / लॉगिन, लोडिंग का इंतज़ार, एक बार बोलना, मालिक के शब्द, चंदू + पट्टी, WhatsApp वहीं */
class WebTapDec31Test {
    private fun src(p: String): String {
        val f = listOf("src/main/java/com/dk/assistant/$p", "app/src/main/java/com/dk/assistant/$p").map(::File).first { it.exists() }
        return f.readText()
    }

    @Test fun bigContainerIsNotTrusted() {
        // पूरा पेज जितना डिब्बा, छोटा बटन = ACTION_CLICK पर भरोसा नहीं
        assertTrue(WebTap.tooBig(1080, 2000, 200, 80, 1080, 2400))
        assertFalse(WebTap.tooBig(220, 90, 200, 80, 1080, 2400))
    }

    @Test fun tapPointUsesVisiblePart() {
        assertEquals(540f to 1000f, WebTap.tapPoint(440, 950, 640, 1050, 1080, 2400, 60, 100))
        assertNull(WebTap.tapPoint(0, 2500, 100, 2600, 1080, 2400, 60, 100))   // स्क्रीन के नीचे = पहले सामने लाओ
        val p = WebTap.tapPoint(100, 0, 300, 200, 1080, 2400, 60, 100)!!
        assertEquals(130f, p.second)   // ऊपर status bar के नीचे वाला हिस्सा
    }

    @Test fun browsersAndWeb() {
        assertTrue(WebTap.browser("com.android.chrome"))
        assertFalse(WebTap.browser("com.whatsapp"))
        assertTrue(WebTap.isWeb("android.webkit.WebView"))
        assertTrue(WebTap.progressLike("android.widget.ProgressBar", null))
        assertTrue(WebTap.progressLike(null, "com.android.chrome:id/progress"))
        assertFalse(WebTap.progressLike("android.widget.Button", "x:id/login"))
        assertTrue(WebTap.settled(false, 10, true))
        assertFalse(WebTap.settled(true, 10, true))
    }

    @Test fun sameStepOnlyOnce() {
        val v = StepVoice()
        assertTrue(v.allow("Login पर टैप कर रहा हूँ।", 0))
        assertFalse(v.allow("Login पर टैप कर रहा हूँ।", 500))
        assertTrue(v.allow("पासवर्ड भर रहा हूँ।", 900))
        assertFalse(v.allow("Login पर टैप कर रहा हूँ।", 5_000))
        assertTrue(v.allow("Login पर टैप कर रहा हूँ।", 30_000))
        assertFalse(v.allow("", 31_000))
    }

    @Test fun ownerWordsGoWithEveryStep() {
        val turns = listOf("amazon पर login करो id rolex123 password abc 456" to 1_000L, "पुरानी बात" to -500_000L)
        val n = OwnerNote.text(turns, 10_000L)
        assertTrue(n.contains("rolex123") && n.contains("OWNER'S OWN WORDS"))
        assertFalse(n.contains("पुरानी बात"))
        assertTrue(OwnerNote.said(turns, "abc456", 10_000L))
        assertFalse(OwnerNote.said(turns, "xyz999", 10_000L))
        assertEquals("", OwnerNote.text(emptyList(), 1L))
        assertTrue(OwnerNote.hereNote("com.whatsapp").contains("Do NOT press back"))
    }

    @Test fun passwordNeverInLine() {
        val a = JSONObject().put("type", "type").put("id", 3).put("text", "abc456")
        val l = AgenticCore.narrate(a, "Password", "typed", secret = true)!!
        assertFalse(l.contains("abc456"))
        assertTrue(l.contains("पासवर्ड"))
    }

    @Test fun chanduOnlyInLive() {
        assertTrue(FloatChar.wantedLive(true, true, true, false, false, true))
        assertFalse(FloatChar.wantedLive(true, true, true, false, false, false))   // लाइव बंद = नहीं
        assertFalse(FloatChar.wantedLive(true, true, true, true, false, true))     // DK ऐप सामने
        assertFalse(FloatChar.wantedLive(true, true, false, false, false, true))   // स्क्रीन बंद
    }

    @Test fun stripBesideChanduInsideScreen() {
        // चंदू दाईं ओर = पट्टी उसके बाएँ, निचला किनारा सिर के पास, स्क्रीन के अंदर
        val (x, y) = StripPlace.place(700, 1400, 300, 390, 1080, 2400, 800, 200, 100)
        assertTrue(x >= 0 && x + 800 <= 1080)
        assertTrue(x + 800 <= 700 + 300)
        assertEquals(1400 + (390 * 0.3f).toInt() - 200, y)
        // चंदू बहुत ऊपर = पट्टी नीचे, फिर भी स्क्रीन में
        val (_, y2) = StripPlace.place(0, 0, 300, 390, 1080, 2400, 800, 200, 100)
        assertTrue(y2 >= 100 && y2 + 200 <= 2400)
        assertEquals(3, CaptionCore.MAX_LINES)
    }

    @Test fun laptopShowsRealStepsThenNote() {
        val items = listOf(CaptionCore.Item(CaptionCore.Kind.USER, "flipkart पर जूते"), CaptionCore.Item(CaptionCore.Kind.DK, "Flipkart खोल रहा हूँ"))
        assertEquals(LaptopNote.Show.WORK, LaptopNote.state(items, 1_000, null, false, true, 2_000).show)
        assertEquals(LaptopNote.Show.NONE, LaptopNote.state(items, 1_000, null, false, false, 60_000).show)
        val r = CaptionCore.Result(true, "कार्ट में जोड़ दिया", 5_000)
        val st = LaptopNote.state(items, 1_000, r, true, false, 6_000)
        assertEquals(LaptopNote.Show.NOTE, st.show)
        assertTrue(st.lines.first().startsWith("✓ "))
        assertEquals("", LaptopNote.typed("abc", 0)); assertEquals("abc", LaptopNote.typed("abc", 10_000))
    }

    @Test fun whatsappOpenChatUsedHere() {
        assertTrue(WaHereRule.useOpen("com.whatsapp", true, "Rahul Sharma", "rahul"))
        assertFalse(WaHereRule.useOpen("com.whatsapp", true, "Amit", "rahul"))
        assertTrue(WaHereRule.useOpen("com.whatsapp", true, "Amit", ""))
        assertFalse(WaHereRule.useOpen("com.android.chrome", true, "Amit", ""))
        assertTrue(WaHereRule.sentSeen(listOf("hello bhai", "10:52 pm"), "", "hello bhai"))
        assertFalse(WaHereRule.sentSeen(listOf("hello bhai"), "hello bhai", "hello bhai"))
    }

    @Test fun wiring() {
        val ar = src("AgentRunner.kt")
        assertTrue(ar.contains("svc.waitPage(apps = apps)") && ar.contains("freshScreen(inApp || shopGoal, inApp)"))
        assertTrue(ar.contains("sv.allow(it, System.currentTimeMillis())"))
        assertTrue(ar.contains("DKState.user(goal, caption = !silent)"))
        assertTrue("कार्ट की पुष्टि नहीं = FAILED", ar.contains("sayFailed(\"मैंने कोशिश की, पर स्क्रीन पर कार्ट में जुड़ने की पुष्टि नहीं दिखी"))
        assertTrue(src("DKAccessibilityScreen.kt").contains("GesturePass.around"))
        assertTrue(src("DKAccessibilityService.kt").contains("if (inWeb(e.node)) return webTap(e, id)"))
        assertTrue(src("agent/android/SocialAgent.kt").contains("WaHere.send(svc, req.contact, req.message)"))
        assertNotNull(src("caption/LiveCaption.kt").let { if (it.contains("StripPlace.place(")) it else null })
    }
}
