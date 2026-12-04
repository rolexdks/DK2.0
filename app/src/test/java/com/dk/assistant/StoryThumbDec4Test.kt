package com.dk.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 4 दिसंबर 2026 (मालिक): थंबनेल डिज़ाइनर + DK डायरेक्टर में नया साँचा; डिज़ाइनर में कहानी पेस्ट करने का बॉक्स
 * (कितनी भी लंबी), खाली = DK की लिखी कहानी; कहानी न लिखी हो तब भी डिज़ाइनर दिखे.
 */
class StoryThumbDec4Test {
    private fun src(n: String): String = listOf("src/main/java/com/dk/assistant/$n", "app/src/main/java/com/dk/assistant/$n").map { File(it) }.first { it.exists() }.readText()

    @Test fun codeBlockPromptExtractedAndLockedStyleAdded() {
        val raw = "चुना गया पीक सीन: कुएँ में रोशनी\nप्लेसमेंट: लड़का बाएँ, टेक्स्ट ऊपर दाएँ\nकैरेक्टर: 10 साल का लड़का, पीला कुर्ता, डरा हुआ\nप्रॉप: लालटेन, गाँव का कुआँ\n" +
            "```text\nA 10-year-old Indian village boy on the left third holding a lantern, glowing light rising from an old well on the right.\n```"
        val fixed = StoryThumb.fix(raw)
        val p = StoryThumb.mainPrompt(fixed)
        assertTrue(p.startsWith("A 10-year-old Indian village boy"))
        assertTrue(p.contains(StoryThumb.DESIGNER_STYLE)); assertTrue(p.endsWith(StoryThumb.NO_TEXT))
        assertFalse(p.contains("```"))
        val shown = StoryThumb.show(fixed)
        assertTrue(shown.contains("मुख्य प्रॉम्प्ट")); assertTrue(shown.contains("कुएँ में रोशनी")); assertFalse(shown.contains("```"))
        // AI ने खुद स्टाइल + मनाही लिख दी = दोबारा नहीं जुड़ती
        val full = "Boy on the right. " + StoryThumb.DESIGNER_STYLE + " No text, no letters, no logos, no watermarks."
        assertEquals(full, StoryThumb.ensureDesigner(full))
        // बिना निशान वाला कच्चा code block भी पढ़ा जाए
        assertEquals("Boy on the right.", StoryThumb.mainPrompt("x\n```\nBoy on the right.\n```"))
    }

    @Test fun pastedStoryUsedInsteadOfDkStoryAndAnyLength() {
        val dk = listOf("रामू: यह DK की कहानी है।")
        val mine = "गोलू ने पुराने कुएँ में चमकती सीढ़ियाँ देखीं।"
        val ask = StoryThumb.request("DK शीर्षक", "", dk, false, "रहस्य", mine)
        assertTrue(ask.contains("Here is my story:")); assertTrue(ask.contains(mine))
        assertFalse(ask.contains("DK की कहानी")); assertFalse(ask.contains("DK शीर्षक"))
        assertTrue(StoryThumb.request("DK शीर्षक", "", dk, false).contains("DK की कहानी"))
        val huge = "शुरुआत। " + "गोलू चलता रहा। ".repeat(20000) + "आख़िरी राज़।"
        val p = StoryThumb.pasted(huge)
        assertTrue(p.length <= StoryThumb.PASTE_MAX + 10); assertTrue(p.startsWith("शुरुआत।")); assertTrue(p.endsWith("आख़िरी राज़।"))
        assertTrue(StoryThumb.PASTE_MAX > StoryThumb.STORY_MAX)
        assertEquals(mine, StoryThumb.pasted("  $mine \n"))
        assertNotEquals(StoryThumbSession.keyFor("t", dk, mine), StoryThumbSession.keyFor("t", dk, ""))
        assertEquals(StoryThumb.key("t", dk), StoryThumbSession.keyFor("t", dk, " "))
    }

    @Test fun designerAlwaysShownWithPasteBox() {
        val s = src("StoryWriterActivity.kt")
        assertTrue(s.contains("कहानी पेस्ट करें (चाहें तो) — खाली छोड़ें तो DK की लिखी कहानी से"))
        assertTrue(s.contains("thumbCard.visibility = View.VISIBLE"))
        assertFalse(s.contains("thumbCard = card(body).apply { visibility = View.GONE }"))
        assertTrue(s.contains("कहानी पेस्ट करें या पहले DK से कहानी लिखवाएँ"))
        assertTrue(s.contains("t.start(this, \"\", \"\", emptyList(), \"\", pasted)"))
    }

    @Test fun directorUsesNewTemplateAndKeepsItsStyle() {
        val s = StoryDirector.SYSTEM
        assertTrue(s.contains(StoryThumb.DESIGNER_TEMPLATE)); assertTrue(s.contains("ONE side only")); assertTrue(s.contains("No text, no letters"))
        assertFalse(s.contains(StoryThumb.TEMPLATE_RULES))
        val line = "Boy on the left, " + StoryThumb.DESIGNER_STYLE
        assertEquals(line, StoryDirector.styleFix(line))
    }
}
