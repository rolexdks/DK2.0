package com.dk.assistant

import com.dk.assistant.agent.social.SocialAction
import com.dk.assistant.agent.social.SocialRequestParser
import com.dk.assistant.agent.social.StoryAsk
import com.dk.assistant.voice.st3.St3Config
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 30 नवंबर 2026 (मालिक): "मेल कैरेक्टर / जार्विस में स्विच करो" = पुरुष आवाज़ + काम की, दोस्त जैसी पर सम्मान वाली बात;
 * "फीमेल में स्विच करो" = वापस. मोटिवेशन वाली स्टोरी = पहले पूछो गैलरी या खुद लिखूँ. वेबसाइट/प्ले स्टोर पर आगे का काम भी.
 * "सब काम रोक दो" = सब तुरंत रुके + island में दिखे.
 */
class MaleSwitchStopNov30Test {
    private val wake = listOf("डीके", "दीके", "डी के", "dk", "d k")
    private fun src(p: String) = listOf(File("src/main/java/com/dk/assistant/$p"), File("app/src/main/java/com/dk/assistant/$p")).first { it.exists() }.readText()

    @Test fun maleSwitchPhrases() {
        for (t in listOf("डीके मेल कैरेक्टर में स्विच करो", "मेल कैरेक्टर में स्विच करो", "जार्विस में स्विच करो", "male character switch karo",
            "मेल वॉइस में बदल दो"))
            assertEquals(t, true, JarvisMode.parse(t))
    }

    @Test fun femaleSwitchBack() {
        for (t in listOf("फीमेल कैरेक्टर में स्विच करो", "डीके फीमेल कैरेक्टर में स्विच करो", "female character switch karo"))
            assertEquals(t, false, JarvisMode.parse(t))
    }

    @Test fun emailIsNotGender() {
        for (t in listOf("मेल भेजो", "ईमेल खोलो", "जीमेल खोलो", "राहुल को मेल कर दो"))
            assertNull(t, JarvisMode.parse(t))
    }

    @Test fun maleStyleIsRespectful() {
        val b = JarvisMode.block()
        assertTrue(b.contains("MALE CHARACTER TALK"))
        assertTrue(b.contains("respectful"))
    }

    @Test fun talkVoicePicksMaleWhenReady() {
        assertEquals(St3Config.MALE_TALK, St3Config.talkVoice("F1", true, null, true))
        assertEquals(St3Config.cleanVoice("F1"), St3Config.talkVoice("F1", true, null, false))
        assertEquals(St3Config.cleanVoice("F1"), St3Config.talkVoice("F1", false, null, true))
    }

    @Test fun stopAllMatches() {
        for (t in listOf("डीके सब काम रोक दो", "सारे काम बंद करो", "सब रोक दो", "इमरजेंसी स्टॉप", "stop everything", "सब काम रुको"))
            assertTrue(t, StopAll.match(t))
        for (t in listOf("सब ऐप बंद करो", "टॉर्च बंद करो", "सब काम मत रोको", "गाना रोक दो", "आज मौसम कैसा है", ""))
            assertFalse(t, StopAll.match(t))
    }

    @Test fun stopAllShowsOnIsland() {
        val at = 1_000_000L
        assertTrue(StopAll.showing(at, at + 1000))
        assertFalse(StopAll.showing(at, at + StopAll.SHOW_MS + 1))
        assertFalse(StopAll.showing(0, at))
        val t = StopAll.task(at)
        assertFalse(t.active)
        assertEquals(StopAll.KEY, t.key)
        val island = src("DKIsland.kt")
        assertTrue(island.contains("StopAll.task"))
        assertTrue(src("AgentRunner.kt").contains("StopAll.match"))
        assertTrue(src("GeminiLiveQueue.kt").contains("StopAll.NOTE"))
    }

    @Test fun siteWorkContinuesAfterOpen() {
        val a = LocalRouter.split("क्रोम में amazon.in वेबसाइट खोलो और डाउनलोड कर दो", wake)
        assertNotNull(a.rest)
        val b = LocalRouter.split("प्ले स्टोर खोलो और whatsapp इंस्टॉल करके ओपन कर दो", wake)
        assertNotNull(b.rest)
        assertTrue(SiteWork.kinds("प्ले स्टोर से whatsapp डाउनलोड करो").contains(SiteWork.Kind.INSTALL))
        assertTrue(SiteWork.kinds("उस ऐप में लॉग इन कर दो").contains(SiteWork.Kind.LOGIN))
        assertNotNull(SiteWork.hint("प्ले स्टोर खोलो और whatsapp इंस्टॉल करके ओपन कर दो"))
        assertNull(SiteWork.hint("आज मौसम कैसा है"))
        assertEquals(300_000L, SiteWork.waitMs("प्ले स्टोर से instagram इंस्टॉल करो"))
        assertEquals(120_000L, SiteWork.waitMs("कैलकुलेटर खोलो"))
        assertTrue(src("AgentRunner.kt").contains("SiteWork.hint(goal)"))
    }

    @Test fun storyAsksGalleryOrWrite() {
        val said = "डीके मोटिवेशन वाला कोई अच्छा सा स्टोरी डाल दो"
        assertEquals(StoryAsk.Next.ASK_SOURCE, StoryAsk.next(true, "", said))
        assertTrue(StoryAsk.question(said).contains("गैलरी"))
        assertTrue(StoryAsk.question(said).contains("मोटिवेशन"))
        assertEquals(StoryAsk.Next.WRITE_FIRST, StoryAsk.next(true, "", "$said • खुद लिखो"))
        assertEquals(StoryAsk.Next.GO, StoryAsk.next(true, "", "$said • गैलरी से लो"))
        assertEquals(StoryAsk.Next.GO, StoryAsk.next(true, "मेहनत करते रहो", "$said • खुद लिखो"))
        assertEquals(StoryAsk.Next.GO, StoryAsk.next(true, "", "ये फोटो स्टोरी में डाल दो और कैप्शन लिख दो"))
        assertEquals(StoryAsk.Next.GO, StoryAsk.next(false, "", said))
        assertEquals(StoryAsk.Next.WRITE_FIRST, StoryAsk.next(true, "", "फोटो मत लो, खुद लिख दो"))
    }

    @Test fun storyTextParsedForStoryOnly() {
        val ok = SocialRequestParser.parse(JSONObject().put("platform", "instagram").put("action", "post_story").put("story_text", "  हार मत मानो  "))
        val r = (ok as SocialRequestParser.Parsed.Ok).r
        assertEquals(SocialAction.POST_STORY, r.action)
        assertEquals("हार मत मानो", r.storyText)
        val s = src("agent/android/SocialAgent.kt")
        assertTrue(s.contains("StoryAsk.next"))
        assertTrue(s.contains("StoryCard.make"))
    }
}
