package com.dk.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 9 दिसंबर 2026 (मालिक): "बॉस / क्रिएटर / डेवलपर से कैसे बात करें" = इंस्टाग्राम ID + प्रोफ़ाइल खोलने की पेशकश; बिना पूछे नहीं, ऐप में कहीं नहीं */
class CreatorContactTest {
    private fun root() = listOf(File("src/main"), File("app/src/main")).first { it.exists() }
    private fun src(n: String) = File(root(), "java/com/dk/assistant/$n").readText()

    @Test fun exactId() {
        assertEquals("rolexdks_creation", CreatorContact.IG_USER)
        assertEquals("https://www.instagram.com/rolexdks_creation/", CreatorContact.PROFILE_URL)
    }

    @Test fun asksOnContactQuestions() {
        for (q in listOf("तुम्हारे बॉस से कैसे बात कर सकते हैं", "आपके क्रिएटर से कैसे बात करें", "तुम्हारे डेवलपर से संपर्क कैसे करूँ",
            "आपके बॉस आपके क्रिएटर से कैसे बात कर सकते हैं", "tumhare boss se baat kaise kare", "How can I contact your developer?",
            "how do i reach your creator", "तुम्हारे बॉस की इंस्टाग्राम आईडी क्या है", "तुम्हें बनाने वाले से बात करनी है"))
            assertTrue(q, CreatorContact.asks(q))
    }

    @Test fun silentOtherwise() {
        for (q in listOf("तुम्हें किसने बनाया", "who made you", "क्या हाल है", "इंस्टाग्राम खोलो", "बॉस आज मौसम कैसा है",
            "तुम्हारा बॉस कौन है", "मुझसे बात करो", "WhatsApp पर मम्मी से बात कराओ", "बॉस, मम्मी से बात करनी है", "एक idea बताओ बॉस"))
            assertFalse(q, CreatorContact.asks(q))
    }

    @Test fun answerHasIdAndOffer() {
        val a = CreatorContact.answer(female = true, english = false)
        assertTrue(a.contains("@rolexdks_creation"))
        assertTrue(a.contains("इंस्टाग्राम प्रोफ़ाइल पर ले जा सकती हूँ"))
        assertTrue(a.contains(AssistantBrand.OWNER_NAME))
        assertTrue(CreatorContact.answer(female = false, english = false).contains("ले जा सकता हूँ"))
        assertTrue(CreatorContact.answer(female = true, english = true).contains("@rolexdks_creation"))
        val sp = CreatorContact.spoken(a)
        assertFalse(sp.contains("rolexdks_creation"))
        assertTrue(sp.contains(CreatorContact.SPOKEN))
    }

    @Test fun openOnlyAfterOfferOrExplicit() {
        val now = 1_000_000L
        assertTrue(CreatorContact.wantsOpen("हाँ ले चलो", now - 10_000, now))
        assertTrue(CreatorContact.wantsOpen("हां खोलो", now - 10_000, now))
        assertTrue(CreatorContact.wantsOpen("yes please", now - 10_000, now))
        assertFalse(CreatorContact.wantsOpen("नहीं रहने दो", now - 10_000, now))
        assertFalse("पेशकश पुरानी", CreatorContact.wantsOpen("हाँ", now - CreatorContact.OFFER_MS - 1, now))
        assertFalse("पेशकश नहीं हुई", CreatorContact.wantsOpen("हाँ", 0L, now))
        assertTrue(CreatorContact.wantsOpen("अपने बॉस की इंस्टाग्राम प्रोफ़ाइल खोलो", 0L, now))
        assertFalse("मालिक की अपनी प्रोफ़ाइल", CreatorContact.wantsOpen("बॉस मेरी इंस्टाग्राम प्रोफ़ाइल खोलो", 0L, now))
        assertTrue(CreatorContact.wantsOpen("इंस्टाग्राम पर rolexdks_creation प्रोफ़ाइल खोलो", 0L, now))
        assertFalse(CreatorContact.wantsOpen("इंस्टाग्राम खोलो", 0L, now))
    }

    @Test fun rulesInPrompts() {
        val r = AssistantBrand.IDENTITY_RULE
        assertTrue(r.contains(CreatorContact.RULE))
        assertTrue(r.endsWith(AssistantBrand.PRIVACY_RULE))
        assertTrue(CreatorContact.RULE.contains("ONLY when") && CreatorContact.RULE.contains("Never mention this ID otherwise"))
        assertTrue(LiveDiet.identity(AssistantBrand.OWNER_NAME).contains(CreatorContact.LIVE_RULE))
        assertTrue(CreatorContact.LIVE_RULE.length < 320)
        assertTrue(CreatorContact.LITE_RULE.length < 170)
        assertTrue(CreatorContact.LITE_RULE.contains("@rolexdks_creation"))
        assertTrue(src("BrainManager.kt").contains("IDENTITY_RULE.replace(CreatorContact.RULE, CreatorContact.LITE_RULE)"))
    }

    @Test fun wiredInAgentAndLive() {
        assertTrue(src("AgentRunner.kt").contains("creatorContact(goal.lowercase().trim())"))
        assertTrue(src("GeminiLiveTools.kt").contains("?: creatorIntercept(name, args)"))
        assertTrue(src("CreatorOpen.kt").contains("com.instagram.android"))
    }

    @Test fun notShownInAppUi() {
        val allowed = setOf("CreatorContact.kt")
        val hits = root().walkTopDown().filter { it.isFile && (it.extension == "kt" || it.extension == "xml" || it.extension == "tsv") }
            .filter { it.name !in allowed && it.readText().contains(CreatorContact.IG_USER) }.map { it.name }.toList()
        assertTrue("ID कहीं और: $hits", hits.isEmpty())
    }
}
