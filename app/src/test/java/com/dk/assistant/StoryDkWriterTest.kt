package com.dk.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 3 दिसंबर 2026, 4:23 (मालिक का "DK Story Writer" spec) */
class StoryDkWriterTest {
    @Test fun rulesInWritingAndAudit() {
        val sys = StoryCraft.system("BASE")
        assertTrue(sys.contains(StoryDkWriter.RULES))
        listOf("DK Story Writer", "PROBLEM LADDER", "NEVER by luck", "the hero pays a real price", "never Marathi", "NEVER camera",
            "E11 PART ENDINGS", "NEVER REPEAT", "SELF-CHECK", "2 min ≈ 300", "30 ≈ 4500")
            .forEach { assertTrue(it, StoryDkWriter.RULES.contains(it)) }
        assertTrue(StoryAudit.WHOLE_POINTS.contains(StoryDkWriter.AUDIT))
        assertTrue(StoryAudit.WHOLE_POINTS.contains("16."))
        assertTrue(StoryAudit.PART_POINTS.contains("owner's DK Story Writer spec"))
        assertTrue(StoryQuality.SYSTEM.contains(StoryDkWriter.AUDIT))
        assertTrue(StoryDkWriter.AUDIT.contains("D9."))
        // पुराने नियम वैसे ही
        assertTrue(sys.contains(StoryRetention.RULES))
    }

    @Test fun suspenseAndTwistAmount() {
        assertEquals(StoryDkWriter.Amount("1-2", "1"), StoryDkWriter.amount(2))
        assertEquals(StoryDkWriter.Amount("2", "1"), StoryDkWriter.amount(5))
        assertEquals(StoryDkWriter.Amount("3-4", "2"), StoryDkWriter.amount(10))
        assertTrue(StoryDkWriter.amount(25).twists.startsWith("3-4"))
        assertEquals("5-7", StoryDkWriter.amount(30).questions)
        // ट्विस्ट AUTOMATIC = गिनती जुड़ी; चुना = नहीं
        assertTrue(StoryOptions(minutes = 10).rules().contains("3-4 open question(s)"))
        assertFalse(StoryOptions(minutes = 10, twist = StoryOpt.TWIST_NONE).rules().contains("SUSPENSE AND TWISTS (automatic"))
        assertEquals(25, StoryOptions(length = StoryOpt.EPIC).storyMinutes())
    }

    @Test fun cameraDirectionsCaught() {
        val bad = "राघव (रोते हुए): माँ!\nकैमरा धीरे से चूल्हे पर जाता है।\nCut to: खेत\nमाँ (धीमे): चुप हो जा।"
        assertEquals(2, StoryDkWriter.camera(bad).size)
        assertTrue(StoryDkWriter.issues(bad).single().text.contains("camera"))
        // "shot" जैसा शब्द किसी और शब्द के अंदर = नहीं; साधारण कहानी = साफ़
        assertTrue(StoryDkWriter.camera("राघव (धीमे): चलो घर चलें।\nनरेशन: शाम हो गई।").isEmpty())
        assertTrue(StoryOptions().adjust(emptyList(), bad, 2).any { it.text.contains("camera") })
    }
}
