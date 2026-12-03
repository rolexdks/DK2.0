package com.dk.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 3 दिसंबर 2026 (मालिक का थंबनेल साँचा): थंबनेल डिज़ाइनर + DK डायरेक्टर, दोनों में वही फ़ॉर्मेट, स्टाइल कभी न बदले */
class StoryThumbTemplateTest {
    @Test fun designerUsesOwnersTemplateAndFormat() {
        val s = StoryThumb.SYSTEM
        listOf("DK Thumbnail Designer, an expert YouTube thumbnail prompt architect", "Do NOT write code, do NOT summarize the story",
            StoryThumb.TEXT_HEAD, StoryThumb.TOP_LINE, StoryThumb.BOTTOM_LINE, StoryThumb.PROMPT_HEAD,
            "2D semi-realistic Indian village storybook illustration style", "thick clean dark outlines", "painterly textured shading",
            StoryThumb.SCENE_SLOT, "very large and close to the camera", "slightly blurred",
            "clean, uncluttered empty area in the opposite top corner for Hindi text",
            "No text, no letters, no watermark, no logo.", "Pick ONLY ONE peak suspense moment", "never the ending", "Never change the art style",
            StoryThumb.EXAMPLE_STORY, "जादुई राज!", "glowing golden stairs").forEach { assertTrue(it, s.contains(it)) }
        assertTrue(s.indexOf(StoryThumb.START) > s.indexOf(StoryThumb.PROMPT_HEAD))
        assertTrue(StoryThumb.EXAMPLE_PROMPT.startsWith(StoryThumb.OPENING) && StoryThumb.EXAMPLE_PROMPT.endsWith(StoryThumb.CLOSING))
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

    @Test fun directorThumbnailUsesSameTemplateAndStyleNotBroken() {
        val s = StoryDirector.SYSTEM
        listOf(StoryThumb.TEMPLATE, StoryThumb.TEXT_HEAD, StoryThumb.TOP_LINE, StoryThumb.BOTTOM_LINE, "थंबनेल AI प्रॉम्प्ट (English):", StoryDirector.STYLE)
            .forEach { assertTrue(it, s.contains(it)) }
        val out = StoryDirector.enrich("AI इमेज prompt: photorealistic old man\n${StoryDirector.THUMB_HEAD}\nForeground on the right side, very large and close to the camera: a farmer with a lantern.")
        assertTrue(out.contains("3D animated cartoon old man"))
        assertTrue(out.contains(StoryThumb.OPENING + " Foreground on the right side"))
        assertTrue(out.contains("realistic human proportions") && out.contains(StoryThumb.CLOSING))
    }

    /** 3 दिसंबर 2026 दोपहर: मालिक के 6 फ़ैसला-नियम - दोनों (डिज़ाइनर + डायरेक्टर) में, पुराना "हमेशा रात/नीली छाया" नहीं */
    @Test fun sixDecisionRulesInDesignerAndDirector() {
        val rules = listOf("6 SMART STORY-DRIVEN DECISION RULES", "Locked Art Style Only", "Genre-Matched Time & Lighting (Day vs. Night)",
            "bright natural daylight, warm golden-hour sunlight", "ONLY if the story is actually horror, mystery, or takes place at night",
            "Smart Character Selection (1 to 3 Max)", "free of unnecessary people", "Purposeful Props & Hand Actions (CTR First)",
            "ONLY if that specific object is a high-CTR turning point", "Complete Character Details", "pain, shock, greed, kindness, anger, or tears",
            "100% Story-Specific Background & Text Space", "never invent unrelated props")
        listOf(StoryThumb.SYSTEM, StoryDirector.SYSTEM).forEach { s -> rules.forEach { assertTrue(it, s.contains(it)) } }
        assertTrue(StoryThumb.SYSTEM.contains("think like a high-CTR YouTube strategist"))
        assertTrue(StoryThumb.SYSTEM.contains("emotional family dramas, and suspense tales"))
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
