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
            "Foreground on the [left/right] side, very large and close to the camera", "Background on the [opposite side], slightly blurred",
            "cold blue/teal shadows contrasting against the warm golden-orange light", "Leave a large, dark, uncluttered empty space in the top [left/right] corner for text",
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
}
