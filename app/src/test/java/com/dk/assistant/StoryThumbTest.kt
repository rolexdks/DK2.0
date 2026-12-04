package com.dk.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 2 दिसंबर 2026 रात: DK थंबनेल डिज़ाइनर + क्वालिटी नियम 11 + दोहराए संवाद की पकड़ */
class StoryThumbTest {
    @Test fun promptExtractedAndShown() {
        val raw = "2. **थंबनेल आइडिया**\nमाई की आँखें\n${StoryThumb.START}\nCinematic 3D, old Indian mother, \"माई का मनीऑर्डर\" big yellow text --ar 16:9\n${StoryThumb.END}\n5. Negative: blurry"
        assertEquals("Cinematic 3D, old Indian mother, \"माई का मनीऑर्डर\" big yellow text --ar 16:9", StoryThumb.mainPrompt(raw))
        val s = StoryThumb.show(raw)
        assertFalse(s.contains(StoryThumb.START)); assertFalse(s.contains(StoryThumb.END)); assertFalse(s.contains("**"))
        assertTrue(s.contains("मुख्य प्रॉम्प्ट")); assertTrue(s.contains("--ar 16:9")); assertTrue(s.contains("Negative: blurry"))
        assertEquals("", StoryThumb.mainPrompt("कुछ नहीं"))
    }

    @Test fun requestWithAndWithoutReference() {
        val parts = listOf("रामू (दबी आवाज़ में): माई?", "माई (धीरे से): आ गया बबुआ।")
        val withRef = StoryThumb.request("माई का मनीऑर्डर", "- रामू (30, बेटा): चुप", parts, true, "पारिवारिक")
        assertTrue(withRef.contains("रेफरेंस थंबनेल")); assertTrue(withRef.contains("माई का मनीऑर्डर"))
        assertTrue(withRef.contains("- रामू (30, बेटा)")); assertTrue(withRef.contains("[भाग 2]")); assertTrue(withRef.contains("पारिवारिक"))
        assertTrue(StoryThumb.request("x", "", parts, false).contains("कोई रेफरेंस फ़ोटो नहीं"))
        val long = List(40) { "रामू: " + "अ".repeat(500) }
        assertTrue(StoryThumb.story(long).length <= StoryThumb.STORY_MAX + 10)
        // 3 दिसंबर 2026: मालिक ने फ़ॉर्मेट बदला - अब सिर्फ़ हिंदी टेक्स्ट + साँचे वाला प्रॉम्प्ट ("16:9" साँचे में; अलग Negative prompt / --ar नहीं)
        // 4 दिसंबर 2026: नया साँचा - 4 लाइन हिंदी सारांश + code block में एक English प्रॉम्प्ट
        listOf("16:9", "Never copy logos", "OUTPUT FORMAT:", "inside a code block", "Here is my story:").forEach { assertTrue(it, StoryThumb.SYSTEM.contains(it) || withRef.contains(it)) }
    }

    @Test fun directorAlsoGivesThumbnailPromptAndReadsCast() {
        assertTrue(StoryDirector.SYSTEM.contains("थंबनेल AI प्रॉम्प्ट (English):"))
        assertTrue(StoryDirector.request("क", listOf("एक"), null, "- गोलू (9, बेटा): शरारती").contains("गोलू (9, बेटा)"))
    }

    @Test fun qualityRulesAdded() {
        val sys = StoryCraft.system(StoryPrompt.SYSTEM)
        assertTrue(sys.startsWith(StoryPrompt.SYSTEM))
        assertTrue(sys.indexOf("11. DK STORY WRITER - PROFESSIONAL STORY QUALITY RULES") > sys.indexOf("10. Owner's SCRIPT-WRITER rules"))
        listOf("LOGIC:", "REAL CHARACTERS:", "NATURAL DIALOGUE:", "EMOTIONAL DEPTH:", "SUSPENSE AND CLIMAX:", "MORAL / SOCIAL MESSAGE:",
            "AI video", "FINAL SELF-REVIEW", "CORE PRINCIPLE").forEach { assertTrue(it, sys.contains(it)) }
        assertTrue(StoryCraft.ENDINGS.none { it == "खुला अंत" })
    }

    @Test fun repeatedDialogueCaught() {
        val p1 = "महाजन (मीठी आवाज़ में): पैसा तो लौटाना ही पड़ेगा काका।\nरामू: हाँ।"
        val p2 = "महाजन (हँसकर): पैसा तो लौटाना ही पड़ेगा काका।\nसुगिया (थकी आवाज़ में): चलो न।"
        assertEquals(listOf("पैसा तो लौटाना ही पड़ेगा काका"), StoryCraft.repeats(listOf(p1, p2)))
        assertTrue(StoryCraft.repeatNote(listOf(p1, p2)).contains("पैसा तो लौटाना ही पड़ेगा काका"))
        assertEquals("", StoryCraft.repeatNote(listOf(p1)))
    }
}
