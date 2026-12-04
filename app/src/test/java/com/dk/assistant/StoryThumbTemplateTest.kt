package com.dk.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 3 दिसंबर 2026 (मालिक का थंबनेल साँचा): थंबनेल डिज़ाइनर + DK डायरेक्टर, दोनों में वही फ़ॉर्मेट, स्टाइल कभी न बदले */
class StoryThumbTemplateTest {
    /** 4 दिसंबर 2026 (मालिक): डिज़ाइनर का पुराना साँचा हटाकर नया साँचा (शब्दशः) - पुराने उदाहरण/फ़ॉर्मेट अब SYSTEM में नहीं */
    @Test fun designerUsesOwnersTemplateAndFormat() {
        val s = StoryThumb.SYSTEM
        assertTrue(s.startsWith(StoryThumb.DESIGNER_TEMPLATE))
        listOf("You are an expert YouTube Thumbnail Strategist and 2D Animation Prompt Engineer", "1. PEAK CTR SCENE SELECTION:",
            "2. COMPOSITION & PLACEMENT (Rule of Thirds):", "3. CHARACTER ACCURACY (Strictly from the Story):", "4. BACKGROUND & LIGHTING:",
            "5. LOCKED ART STYLE:", StoryThumb.DESIGNER_STYLE, "6. STRICT NEGATIVE CONSTRAINTS (NO TEXT):", "OUTPUT FORMAT:",
            "चुना गया पीक सीन (Peak Hook Scene)", "हाथ में प्रॉप और बैकग्राउंड", "inside a code block").forEach { assertTrue(it, s.contains(it)) }
        assertFalse(s.contains("DK Thumbnail Designer, an expert YouTube thumbnail prompt architect"))
        assertFalse(s.contains(StoryThumb.EXAMPLE_STORY))
        assertFalse(s.contains("3D Pixar-like / realistic / 2D cartoon"))
    }

    @Test fun promptForcedIntoTemplateAndCopiedClean() {
        assertEquals(StoryThumb.OPENING + " Foreground on the left side: a boy. " + StoryThumb.CLOSING,
            StoryThumb.ensure("\"YouTube thumbnail, 16:9, Foreground on the left side: a boy.\""))
        val ok = StoryThumb.EXAMPLE_PROMPT
        assertEquals(ok, StoryThumb.ensure("\"$ok\""))
        val raw = "**${StoryThumb.TEXT_HEAD}**\n${StoryThumb.TOP_LINE} सूखे कुएं का\n\n**${StoryThumb.PROMPT_HEAD}**\n${StoryThumb.START}\n\"$ok\"\n${StoryThumb.END}"
        assertEquals(ok, StoryThumb.mainPrompt(StoryThumb.fix(raw)))
        assertTrue(StoryThumb.show(StoryThumb.fix(raw)).contains("सूखे कुएं का"))
        assertTrue(StoryThumb.request("x", "", listOf("रामू: हाँ।"), true).contains("स्टाइल साँचे वाली ही"))
    }

    /** 4 दिसंबर 2026 (मालिक: "डायरेक्टर में भी यही टेम्पलेट"): डायरेक्टर का थंबनेल = डिज़ाइनर वाला नया साँचा; बाकी प्लान 3D कार्टून */
    @Test fun directorThumbnailUsesSameTemplateAndStyleNotBroken() {
        val s = StoryDirector.SYSTEM
        listOf(StoryThumb.DESIGNER_TEMPLATE, "थंबनेल AI प्रॉम्प्ट (English):", StoryDirector.STYLE).forEach { assertTrue(it, s.contains(it)) }
        assertFalse(s.contains(StoryThumb.TEMPLATE)); assertFalse(s.contains(StoryThumb.TEXT_HEAD))
        val out = StoryDirector.enrich("AI इमेज prompt: photorealistic old man\n${StoryDirector.THUMB_HEAD}\nForeground on the right side, very large and close to the camera: a farmer with a lantern.")
        assertTrue(out.contains("3D animated cartoon old man"))
        assertTrue(out.contains("a farmer with a lantern. " + StoryThumb.DESIGNER_STYLE))
        assertTrue(out.contains("semi-realistic") && out.contains(StoryThumb.NO_TEXT))
    }

    /** 3 दिसंबर 2026 दोपहर: मालिक के 6 फ़ैसला-नियम - दोनों (डिज़ाइनर + डायरेक्टर) में, पुराना "हमेशा रात/नीली छाया" नहीं */
    @Test fun sixDecisionRulesInDesignerAndDirector() {
        val rules = listOf("6 SMART STORY-DRIVEN DECISION RULES", "Locked Art Style Only", "Genre-Matched Time & Lighting (Day vs. Night)",
            "bright natural daylight, warm golden-hour sunlight", "ONLY if the story is actually horror, mystery, or takes place at night",
            "Smart Character Selection (1 to 3 Max)", "free of unnecessary people", "Purposeful Props & Hand Actions (CTR First)",
            "ONLY if that specific object is a high-CTR turning point", "Complete Character Details", "pain, shock, greed, kindness, anger, or tears",
            "100% Story-Specific Background & Text Space", "never invent unrelated props")
        // 4 दिसंबर 2026: डिज़ाइनर + डायरेक्टर दोनों अब नए साँचे पर; 6 नियम पुराने साँचे (TEMPLATE_RULES) में ही बचे
        rules.forEach { assertTrue(it, StoryThumb.TEMPLATE_RULES.contains(it)) }
        assertEquals(StoryThumb.OPENING + " " + StoryThumb.SCENE_SLOT + ". " + StoryThumb.CLOSING, StoryThumb.TEMPLATE)
        listOf(StoryThumb.SYSTEM, StoryDirector.SYSTEM).forEach { assertFalse(it.contains("night/dusk") || it.contains("cold blue/teal shadows contrasting")) }
        // दोनों उदाहरण साँचे में: रात वाला रहस्य + दिन वाली परिवार की कहानी
        listOf(StoryThumb.EXAMPLE_PROMPT, StoryThumb.EXAMPLE2_PROMPT).forEach {
            assertTrue(it.startsWith(StoryThumb.OPENING) && it.endsWith(StoryThumb.CLOSING)); assertFalse(it.contains("["))
            assertEquals(it, StoryThumb.ensure(it))
        }
        assertTrue(StoryThumb.EXAMPLE2_PROMPT.contains("daylight") && !StoryThumb.EXAMPLE2_PROMPT.contains("night"))
        assertTrue(StoryThumb.EXAMPLE2_PROMPT.contains("top right corner") && StoryThumb.EXAMPLE2_PROMPT.contains("left side"))
    }
}
