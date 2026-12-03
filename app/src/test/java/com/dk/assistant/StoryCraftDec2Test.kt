package com.dk.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 2 दिसंबर 2026: कहानी - कस्टम लंबाई/किरदार, हर बार अलग, 80/20, रेफरेंस बिना नक़ल, आवाज़ का चुनाव */
class StoryCraftDec2Test {
    @Test fun customMinutesAndChars() {
        assertEquals(2, StoryCraft.minutes("2"))
        assertEquals(5, StoryCraft.minutes("५ मिनट"))
        assertNull(StoryCraft.minutes("0")); assertNull(StoryCraft.minutes("90")); assertNull(StoryCraft.minutes("abc"))
        assertEquals(5, StoryCraft.chars("5 किरदार")); assertNull(StoryCraft.chars("")); assertNull(StoryCraft.chars("40"))
    }

    @Test fun shortStoriesAreShort() {
        // 3 दिसंबर 2026 दोपहर: 150 शब्द/मिनट; 2-3 मिनट = एक भाग; 10 मिनट = 3 भाग x 500
        assertEquals(1, StoryPlan.parts(1)); assertEquals(150, StoryPlan.perPart(1, 1))
        assertEquals(1, StoryPlan.parts(2)); assertEquals(300, StoryPlan.perPart(2, 1))
        assertEquals(1, StoryPlan.parts(3)); assertEquals(2, StoryPlan.parts(5))
        assertEquals(3, StoryPlan.parts(10)); assertEquals(500, StoryPlan.perPart(10, 3))
        assertTrue(StoryPlan.request("x", 1, 1, 1).contains("about 150 Hindi words"))
        assertTrue(StoryPlan.request("x", 1, 1, 1).contains("moral"))
    }

    @Test fun eachStoryPicksSomethingNew() {
        val p1 = StoryCraft.pick(emptyList(), 1)
        val past = listOf(StoryCraft.Past("पहली", "", listOf("रामू"), p1.villain, p1.shape, p1.setting, 1))
        repeat(20) { seed ->
            val p = StoryCraft.pick(past, seed.toLong())
            assertNotEquals(p1.villain, p.villain); assertNotEquals(p1.shape, p.shape); assertNotEquals(p1.setting, p.setting)
        }
        val e = StoryCraft.firstExtra(3, p1, past)
        assertTrue(e.contains("exactly 3 named characters")); assertTrue(e.contains("पहली")); assertTrue(e.contains("रामू"))
    }

    @Test fun historyRoundTrip() {
        val all = StoryCraft.add(emptyList(), StoryCraft.Past("क", "विषय", listOf("सीता", "गोलू"), "सूदखोर महाजन", "x", "y", 5))
        assertEquals(all, StoryCraft.parse(StoryCraft.json(all)))
        assertTrue(StoryCraft.parse("खराब").isEmpty())
    }

    @Test fun dialogueRatioMeasuredAndFixed() {
        val story = "रामू (गुस्से में): काहे रे, पैसा कहाँ गया?\nसीता (धीमे से): भइया, हम नहीं जानते।\nरात हो गई।"
        assertTrue(StoryCraft.dialogueShare(story) > 70)
        assertEquals(listOf("रामू", "सीता"), StoryCraft.names(story).sorted().reversed().sorted())
        val narr = "गाँव में बहुत दिन से बारिश नहीं हुई थी और खेत सूख रहे थे। लोग परेशान थे।\nरामू: चलो।"
        assertTrue(StoryCraft.ratioNote(narr).contains("80% dialogue"))
        assertEquals("", StoryCraft.ratioNote(story))
    }

    @Test fun referenceNeverCopied() {
        val ref = "राजा ने अपने बेटे से कहा कि तुम कल सुबह जंगल में जाकर सोने का हिरण लाओगे वरना राज्य छोड़ दोगे"
        val copy = "फिर उसने कहा तुम कल सुबह जंगल में जाकर सोने का हिरण लाओगे और कुछ नहीं"
        assertTrue(StoryCraft.copied(ref, copy).isNotEmpty())
        assertTrue(StoryCraft.copied(ref, "मुन्नी (हँसते हुए): अम्मा, आज मेला चलोगी न?").isEmpty())
        assertTrue(StoryCraft.refExtra(ref).contains("nothing copied"))
        assertEquals("", StoryCraft.refExtra("  "))
        assertTrue(StoryCraft.fixNote(ref, copy).contains("matched the reference"))
        assertTrue(StoryCraft.fixNote("", "एक बार की बात है, गाँव में").contains("एक बार की बात है"))
    }

    @Test fun rulesAddedOldPromptKept() {
        val sys = StoryCraft.system(StoryPrompt.SYSTEM)
        assertTrue(sys.startsWith(StoryPrompt.SYSTEM))
        listOf("VILLAIN", "MORAL", "PROVERBS", "Bhojpuri", "REFERENCE STORY", "PROFESSIONAL HUMAN", "80% / NARRATION 20%").forEach { assertTrue(it, sys.contains(it)) }
        assertEquals(StoryCraft.Tts.GEMINI, StoryCraft.tts("GEMINI")); assertEquals(StoryCraft.Tts.AUTO, StoryCraft.tts(null))
    }

    @Test fun wired() {
        fun src(n: String) = listOf(java.io.File("src/main/java/com/dk/assistant/$n"), java.io.File("app/src/main/java/com/dk/assistant/$n")).first { it.exists() }.readText()
        assertTrue(src("StoryWriter.kt").contains("ai.write(StoryCraft.system(StoryPrompt.SYSTEM), msgs)"))
        assertTrue(src("StoryVoice.kt").contains("if (engine != StoryCraft.Tts.GEMINI) if (St3Store.coreReady(c))"))
        assertTrue(src("StoryWriterActivity.kt").contains("StoryVoice.render(this@StoryWriterActivity, i, lines, tts())"))
        assertFalse(src("StoryWriter.kt").contains("ContentPlan"))
    }
}
