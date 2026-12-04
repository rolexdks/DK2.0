package com.dk.assistant

import com.dk.assistant.agent.core.Box
import com.dk.assistant.agent.core.PlayInstall
import com.dk.assistant.agent.core.ScreenObservation
import com.dk.assistant.agent.core.UiElement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 30 नवंबर 2026 (मालिक: "Play Store से इंस्टॉल - सिर्फ़ सर्च करता है, Install नहीं; अलग एजेंट, इंस्टॉल होते ही बताए") */
class PlayInstallAgentNov30Test {
    private fun src(rel: String) = listOf(File("src/main/java/com/dk/assistant/$rel"), File("app/src/main/java/com/dk/assistant/$rel")).first { it.exists() }.readText()
    private var n = 0
    private fun el(text: String, top: Int, clickable: Boolean = false, enabled: Boolean = true, left: Int = 40, right: Int = 600, h: Int = 90, desc: String = "") =
        UiElement(n++, text, desc, clickable = clickable, enabled = enabled, bounds = Box(left, top, right, top + h))
    private fun obs(vararg e: UiElement, pkg: String = PlayInstall.VENDING) = ScreenObservation(1, pkg, e.toList())

    @Test fun understands_the_ask() {
        assertEquals("instagram", PlayInstall.want("प्ले स्टोर से इंस्टाग्राम इंस्टॉल कर दो"))
        assertEquals("whatsapp", PlayInstall.want("Play Store pe jake whatsapp install karo"))
        assertEquals("instagram", PlayInstall.want("इंस्टाग्राम का APK इंस्टॉल करो"))        // आम ऐप का "APK" = Play Store
        assertNull(PlayInstall.want("chrome से xyz वेबसाइट का APK डाउनलोड करके इंस्टॉल करो"))
        assertNull(PlayInstall.want("instagram अनइंस्टॉल कर दो"))
        assertNull(PlayInstall.want("इंस्टाग्राम इंस्टॉल है क्या"))
        assertEquals("com.instagram.android", PlayInstall.pkgFor("Instagram"))
        assertEquals("market://details?id=com.whatsapp", PlayInstall.detailsUrl("com.whatsapp"))
        assertTrue(PlayInstall.searchUrl("ludo king").startsWith("market://search?q=ludo+king"))
        assertTrue(PlayInstall.wantsOpen("इंस्टाग्राम इंस्टॉल करके खोल दो"))
        assertFalse(PlayInstall.wantsOpen("प्ले स्टोर खोल के इंस्टाग्राम इंस्टॉल करो"))
    }

    @Test fun details_page_install_then_busy_then_open() {
        val title = el("Instagram", 400)
        val install = el("Install", 700, clickable = true)
        val s = PlayInstall.step(obs(title, el("Instagram", 470), install), "instagram", tapped = false)
        assertEquals(PlayInstall.Step.Tap(install, PlayInstall.Kind.INSTALL), s)
        // डाउनलोड चल रहा: Cancel + बंद Open = अभी नहीं हुआ
        val busy = PlayInstall.step(obs(title, el("45% of 50 MB", 620), el("Cancel", 700, true), el("Open", 700, true, enabled = false, left = 620, right = 1000)), "instagram", true)
        assertEquals(PlayInstall.Step.Busy(45), busy)
        val done = PlayInstall.step(obs(title, el("Uninstall", 700, true), el("Open", 700, true, left = 620, right = 1000)), "instagram", true)
        assertEquals(PlayInstall.Step.Installed(already = false), done)
        // बिना दबाए Open = पहले से था
        assertEquals(PlayInstall.Step.Installed(already = true), PlayInstall.step(obs(title, el("खोलें", 700, true)), "instagram", false))
        assertEquals(PlayInstall.Step.Installed(already = true, update = true), PlayInstall.step(obs(title, el("अपडेट करें", 700, true)), "instagram", false))
    }

    @Test fun search_results_skip_ads_and_other_cards() {
        val ad = el("Ad", 300, h = 40); val adTitle = el("Some Other App", 320); val adBtn = el("Install", 330, true, left = 800, right = 1000)
        val t = el("Ludo King", 700); val btn = el("इंस्टॉल करें", 710, true, left = 800, right = 1000)
        val next = el("Ludo Star", 1000); val nextBtn = el("Open", 1010, true, left = 800, right = 1000)
        val s = PlayInstall.step(obs(ad, adTitle, adBtn, t, btn, next, nextBtn), "ludo king", false)
        assertEquals(PlayInstall.Step.Tap(btn, PlayInstall.Kind.INSTALL), s)
        // कार्ड पर बटन नहीं = ऐप का पेज खोलो
        val only = el("Ludo King", 700)
        assertEquals(PlayInstall.Step.Tap(only, PlayInstall.Kind.TITLE), PlayInstall.step(obs(only, el("Ludo Star", 1000)), "ludo king", false))
    }

    @Test fun dialogs_paid_signin_notfound() {
        val c = el("जारी रखें", 1500, true, h = 120)
        // 4 दिसंबर 2026: खाता/लॉगिन वाली स्क्रीन = रुककर मालिक से पूछो (अपने-आप "जारी रखें" नहीं)
        assertEquals(PlayInstall.Step.NeedUser("Complete account setup"), PlayInstall.step(obs(el("Complete account setup", 1200), c), "x", true))
        assertEquals(PlayInstall.Step.Tap(c, PlayInstall.Kind.DIALOG), PlayInstall.step(obs(el("Download over Wi-Fi only?", 1200), c), "x", true))
        assertTrue(PlayInstall.step(obs(el("Minecraft", 400), el("₹650.00", 700, true)), "minecraft", false) is PlayInstall.Step.Paid)
        assertEquals(PlayInstall.Step.SignIn, PlayInstall.step(obs(el("Sign in", 700, true)), "x", false))
        assertEquals(PlayInstall.Step.NotFound, PlayInstall.step(obs(el("Item not found.", 700)), "x", false))
        assertEquals(PlayInstall.Step.Wait, PlayInstall.step(obs(el("Install", 700, true), pkg = "com.android.chrome"), "x", false))
        assertEquals(10, PlayInstall.score("instagram", "Instagram"))
        assertEquals(0, PlayInstall.score("instagram", "Facebook"))
        assertEquals("Ludo King", PlayInstall.nice(null, "ludo king"))
        assertEquals("Instagram डाउनलोड हो रहा है… 30%", PlayInstall.progressLine("Instagram", 30))
    }

    @Test fun wired_in_agent_and_live() {
        val a = src("AgentRunner.kt")
        assertTrue(a.contains("PlayInstall.want(goal)") && a.contains("PlayInstallAgent.run(svc, goal, app)"))
        val q = src("GeminiLiveQueue.kt")
        assertTrue(q.contains("val install = com.dk.assistant.agent.core.PlayInstall.want(req) != null"))
        assertTrue(q.contains("val q = if (install) null else LiveFast.pick(req, wake, fg)"))
        val g = src("agent/android/PlayInstallAgent.kt")
        assertTrue(g.contains("ACTION_PACKAGE_ADDED") && g.contains("इंस्टॉल हो गया"))
    }
}
