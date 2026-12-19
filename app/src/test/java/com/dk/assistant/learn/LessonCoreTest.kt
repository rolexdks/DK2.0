package com.dk.assistant.learn

import com.dk.assistant.agent.learn.LessonCore
import com.dk.assistant.agent.learn.LessonCore.Kind
import com.dk.assistant.agent.shop.ShopCore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 19 दिसंबर 2026: लोकल मेमोरी -> स्पष्टीकरण -> Self-Reflection -> अगली बार वही सीख पहले */
class LessonCoreTest {
    private fun src(n: String) = listOf(File("src/main/java/com/dk/assistant/$n"), File("app/src/main/java/com/dk/assistant/$n")).first { it.exists() }.readText()

    private val okRun = listOf("1. CLICK @540,200 \"Search\" [tree] -> ok", "2. TYPE \"sugar 1 kg\" [tree] -> typed", "3. DONE [tree] -> ok")
    private val badRun = listOf("1. CLICK @540,200 \"Search\" [vision] -> gesture failed", "2. CLICK @900,300 [vision] -> gesture failed")

    @Test fun reflect_goodAndTrouble() {
        val l = LessonCore.reflect(Kind.APP, "com.zeptoconsumerapp", "Zepto में चीनी खोजो", true, okRun, "", false, 10L)
        assertTrue(l.ok); assertEquals("com.zeptoconsumerapp", l.key)
        assertTrue(l.good, l.good.contains("CLICK \"Search\"") && l.good.contains("TYPE \"sugar 1 kg\""))
        assertFalse("बिंदु नहीं रखते", l.good.contains("540"))
        val b = LessonCore.reflect(Kind.APP, "com.x", "x में y", false, badRun, "यह बटन नहीं मिल रहा है", true, 11L)
        assertFalse(b.ok); assertTrue(b.trouble.contains("यह बटन नहीं मिल रहा है") && b.trouble.contains("gesture failed")); assertTrue(b.vision)
        val s = LessonCore.reflect(Kind.WEB, "site.com", "लॉग-इन password: abc123 OTP 445566", true, okRun, "", false, 12L)
        assertFalse(s.goal, s.goal.contains("abc123") || s.goal.contains("445566"))
    }

    @Test fun merge_sameTaskCounts_capPerKey() {
        val a = LessonCore.reflect(Kind.APP, "com.a", "Zepto में चीनी खोजो", true, okRun, "", false, 1L)
        val b = a.copy(at = 2L)
        val m = LessonCore.merge(LessonCore.merge(emptyList(), a), b)
        assertEquals(1, m.size); assertEquals(2, m[0].count)
        var many = emptyList<LessonCore.Lesson>()
        for (i in 1..25) many = LessonCore.merge(many, a.copy(goal = "काम$i चीज़$i सामान$i", at = i.toLong()))
        assertEquals(LessonCore.MAX_PER_KEY, many.size)
        assertEquals(25L, many.maxOf { it.at })
        assertTrue(LessonCore.merge(emptyList(), a.copy(key = "")).isEmpty())
    }

    @Test fun relevant_block_visionFirst() {
        val good = LessonCore.reflect(Kind.APP, "com.a", "Zepto में चीनी खोजो", true, okRun, "", true, 5L)
        val bad = LessonCore.reflect(Kind.APP, "com.a", "Zepto में दूध खोजो", false, badRun, "बटन नहीं मिला", true, 6L)
        val other = LessonCore.reflect(Kind.APP, "com.b", "कुछ और", true, okRun, "", false, 7L)
        val list = listOf(good, bad, other)
        val rel = LessonCore.relevant(list, Kind.APP, "com.a", "Zepto में चीनी खोजो")
        assertEquals(2, rel.size); assertEquals(good, rel[0])
        val block = LessonCore.block(rel, LessonCore.visionFirst(list, Kind.APP, "com.a"))
        assertTrue(block.contains("PAST EXPERIENCE") && block.contains("WORKED") && block.contains("FAILED") && block.contains("NEED_VISION early"))
        assertEquals("", LessonCore.block(emptyList()))
        assertFalse(LessonCore.visionFirst(list, Kind.APP, "com.b"))
        // वेबसाइट: subdomain भी वही साइट
        val w = LessonCore.reflect(Kind.WEB, "autodraft.ai", "ड्राफ्ट बनाओ", true, okRun, "", false, 8L)
        assertEquals(1, LessonCore.relevant(listOf(w), Kind.WEB, "app.autodraft.ai", "ड्राफ्ट").size)
    }

    @Test fun shopping_preferredApp_deepLink() {
        val z1 = LessonCore.reflect(Kind.SHOP, "zepto", "चीनी मँगाओ", true, okRun, "", true, 1L, pick = "GROCERY")
        val z2 = z1.copy(goal = "दूध मँगाओ", at = 2L)
        assertEquals("zepto", LessonCore.preferredApp(listOf(z1, z2), ShopCore.Category.GROCERY, listOf("blinkit", "zepto")))
        assertNull("एक ही बार = पूछो", LessonCore.preferredApp(listOf(z1), ShopCore.Category.GROCERY, listOf("blinkit", "zepto")))
        assertNull("ऐप फ़ोन में नहीं", LessonCore.preferredApp(listOf(z1, z2), ShopCore.Category.GROCERY, listOf("blinkit")))
        val b3 = z1.copy(key = "blinkit", at = 3L)
        assertNull("आख़िरी दो अलग", LessonCore.preferredApp(listOf(z1, z2, b3), ShopCore.Category.GROCERY, listOf("blinkit", "zepto")))
        val linkFail = LessonCore.reflect(Kind.SHOP, "zepto", "चीनी", true,
            listOf("1. DEEPLINK \"sugar\" [link] -> not found", "2. SEARCH \"sugar\" [hybrid] -> ok"), "", true, 9L)
        assertTrue(LessonCore.deepLinkBad(listOf(z1, linkFail), "zepto"))
        val linkOk = LessonCore.reflect(Kind.SHOP, "zepto", "चीनी", true, listOf("1. DEEPLINK \"sugar\" [link] -> ok"), "", true, 10L)
        assertFalse(LessonCore.deepLinkBad(listOf(linkFail, linkOk), "zepto"))
    }

    @Test fun encodeDecode() {
        val l = LessonCore.reflect(Kind.SHOP, "zepto", "चीनी मँगाओ", true, okRun, "", true, 42L, pick = "GROCERY")
        assertEquals(listOf(l), LessonCore.decode(LessonCore.encode(listOf(l))))
        assertTrue(LessonCore.decode("टूटी फ़ाइल").isEmpty()); assertTrue(LessonCore.decode(null).isEmpty())
        assertTrue(LessonCore.hindi(l).startsWith("✓ zepto"))
    }

    @Test fun clarify_conflicts() {
        val veg = listOf("मैं शाकाहारी हूँ")
        val a = LessonCore.clarify("Zomato से चिकन बिरयानी मंगवाओ", veg)
        assertNotNull(a); assertEquals(LessonCore.Doubt.VEG_PROFILE, a!!.doubt)
        assertEquals("Zomato से चिकन बिरयानी मंगवाओ", LessonCore.resolve("Zomato से चिकन बिरयानी मंगवाओ", a, "हाँ"))
        assertNull(LessonCore.resolve("Zomato से चिकन बिरयानी मंगवाओ", a, "नहीं"))
        assertNull("प्रोफ़ाइल में कुछ नहीं = साफ़", LessonCore.clarify("Zomato से चिकन बिरयानी मंगवाओ", emptyList()))
        assertNull(LessonCore.clarify("वेज पिज़्ज़ा ऑर्डर करो", veg))

        val both = LessonCore.clarify("वेज और नॉन वेज पिज़्ज़ा मंगवाओ", emptyList())
        assertEquals(LessonCore.Doubt.VEG_BOTH, both?.doubt)
        val r = LessonCore.resolve("वेज और नॉन वेज पिज़्ज़ा मंगवाओ", both!!, "नॉन वेज")!!
        assertTrue(r, r.endsWith("नॉन-वेज") && ShopCore.filters(r).veg == false)

        val two = LessonCore.clarify("Zepto या Blinkit से दूध मँगाओ", emptyList())
        assertEquals(LessonCore.Doubt.TWO_APPS, two?.doubt)
        val g = LessonCore.resolve("Zepto या Blinkit से दूध मँगाओ", two!!, "ब्लिंकिट")!!
        assertEquals("blinkit", ShopCore.namedApp(g)?.id); assertFalse(g, g.lowercase().contains("zepto"))
        assertNull(LessonCore.resolve("Zepto या Blinkit से दूध मँगाओ", two, "पता नहीं"))

        val cb = LessonCore.clarify("सबसे सस्ता और सबसे अच्छा फ़ोन कवर ऑर्डर करो", emptyList())
        assertEquals(LessonCore.Doubt.CHEAP_BEST, cb?.doubt)
        assertFalse(LessonCore.resolve("सबसे सस्ता और सबसे अच्छा फ़ोन कवर ऑर्डर करो", cb!!, "सस्ता वाला")!!.contains("अच्छा"))

        assertNull(LessonCore.clarify("Zepto से एक किलो चीनी मँगाओ", veg))
        assertNull(LessonCore.clarify("टॉर्च चालू करो और फिर ब्लूटूथ बंद करो", emptyList()))
    }

    @Test fun wiring() {
        val h = src("agent/hybrid/HybridAgent.kt")
        assertTrue(h.contains("AgentLessons.block(") && h.contains("AgentLessons.reflect(") && h.contains("val goalP = goal + past.orEmpty()"))
        val w = src("agent/web/WebAgent.kt")
        assertTrue(w.contains("AgentLessons.block(") && w.contains("AgentLessons.reflect(") && w.contains("WebCore.domPrompt(goalP,"))
        val s = src("agent/shop/ShopAgent.kt")
        assertTrue(s.contains("LessonCore.preferredApp(") && s.contains("AgentLessons.reflect(") && s.contains("LessonCore.deepLinkBad("))
        val r = src("AgentRunner.kt")
        assertTrue(r.contains("private suspend fun clarified(goal: String): String?") && r.contains("AgentLessons.profile(svc)"))
        assertTrue(r.contains("val g = clarified(goal) ?: return true"))
        val st = src("agent/learn/AgentLessons.kt")
        assertTrue("इनकॉग्निटो = न पढ़ो, न लिखो", st.contains("FeatureFlags.INCOGNITO") && st.contains("Memory.personalOn(c)"))
        assertTrue(src("SettingsBrain.kt").contains("agentLessonsCard()"))
    }
}
