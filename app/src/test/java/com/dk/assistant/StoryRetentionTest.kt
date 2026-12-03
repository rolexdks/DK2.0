package com.dk.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 3 दिसंबर 2026, 2:37 (मालिक: नियम 7-11 लिखते वक़्त + डबल चेक में; हर भाषा में दमदार हुक; मिक्स = सिर्फ़ टोन; लिखो → जाँचो → लिखो... चक्कर) */
class StoryRetentionTest {
    private val a = StoryOptions()

    @Test fun rulesInWriterAndBothChecks() {
        val sys = StoryCraft.system(StoryPrompt.SYSTEM)
        listOf("17. OWNER RULES 7-11", "HOOK IN ANY LANGUAGE", "YOUTUBE AUDIENCE RETENTION", "NATURAL DIALOGUE AND NARRATION", "ORIGINALITY AND CREATIVITY",
            "CHARACTER GROWTH", "FINAL SCRIPT AUDIT").forEach { assertTrue(it, sys.contains(it)) }
        // लिखते वक़्त की आख़िरी जाँच + "दोबारा जाँचो" (पूरी + भाग)
        assertTrue(StoryQuality.SYSTEM.contains(StoryRetention.AUDIT))
        assertTrue(StoryAudit.WHOLE_POINTS.contains("15.") && StoryAudit.WHOLE_POINTS.contains(StoryRetention.AUDIT))
        assertTrue(StoryAudit.PART_POINTS.contains("owner rules 7-11"))
        listOf("R1.", "R5.", "R9.", "Script Editor", "climax powerful and logical").forEach { assertTrue(it, StoryRetention.AUDIT.contains(it)) }
    }

    @Test fun codeChecksEveryLanguage() {
        val slow = "नरेशन: एक गाँव में रामू रहता था।\nरामू: चलो।"
        assertTrue(StoryRetention.slowStart(slow))
        assertFalse(StoryRetention.slowStart("रामू: कुएँ से ये आवाज़ कैसी?"))
        assertTrue(a.adjust(emptyList(), slow, 1).any { it.severe && it.text.contains("powerful hook") })
        assertTrue(a.adjust(emptyList(), slow, 2).none { it.text.contains("powerful hook") })
        assertTrue(a.copy(hook = false).adjust(emptyList(), slow, 1).none { it.text.contains("powerful hook") })
        val en = a.copy(language = StoryOptions.LANG_EN)
        assertTrue(en.adjust(emptyList(), "Narration: Once upon a time there was a boy.\nRam: Come.", 1).any { it.text.contains("powerful hook") })
        // उपदेश, दोहराव
        val preach = "दादा: बेटा, जीवन में हमेशा सच बोलना।\nरामू: हाँ।\nदादा: हमें चाहिए कि सबकी मदद करें।"
        assertEquals(2, StoryRetention.preachy(preach).size)
        assertTrue(a.adjust(emptyList(), preach, 2).any { it.severe && it.text.contains("preaching") })
        val rep = "रामू: अब मैं ये गाँव छोड़ दूँगा।\nसीता: क्यों?\nरामू: अब मैं ये गाँव छोड़ दूँगा!"
        assertEquals(1, StoryRetention.repeated(rep).size)
        assertTrue(a.adjust(emptyList(), rep, 2).any { it.text.contains("same dialogue line used twice") })
        assertTrue(StoryRetention.repeated("रामू: हाँ।\nसीता: हाँ।").isEmpty())
    }

    @Test fun mixIsToneOnly() {
        val mix = a.copy(language = StoryOptions.LANG_MIX)
        val r = mix.rules()
        listOf("ONLY THE EASTERN TONE, NOT THE BHOJPURI LANGUAGE", "Hindi words and Hindi grammar", "NO Bhojpuri verbs").forEach { assertTrue(it, r.contains(it)) }
        assertFalse(r.contains("20% light eastern"))
        assertTrue(a.copy(language = StoryOptions.LANG_EAST).rules().contains("ONLY the tone"))
        // एक भी भोजपुरी क्रिया = पकड़ (पहले 2 चाहिए थे)
        val one = "मोहन: ऊ खेत में बा।"
        assertEquals(1, StoryDialect.bhojLines(one).size)
        assertTrue(StoryDialect.heavyLines(one).isEmpty())
        assertTrue(mix.adjust(emptyList(), one, 2).any { it.text.contains("only the eastern TONE") })
        assertTrue(StoryDialect.bhojLines("मोहन: अरे भैया, चलो न।\nरामू: काका, सुनो जी।").isEmpty())
    }

    @Test fun rewriteThenCheckAgainLoop() {
        // 3 दिसंबर 2026, 3:42 (मालिक): अब "दोबारा लिखो" एक बार दबाया = अपने-आप लिखो → पूरा भाग जाँचो → ✓ (कम से कम 5 बार / जितने भाग)
        assertEquals(5, StoryRecheck.fixRounds(3)); assertEquals(7, StoryRecheck.fixRounds(7))
        val dir = listOf("src/main/java/com/dk/assistant", "app/src/main/java/com/dk/assistant").map { File(it) }.first { it.exists() }
        val audit = File(dir, "StoryAudit.kt").readText()
        assertTrue(audit.contains("StoryRecheck.fixRounds(s.parts.size)"))
        assertTrue(audit.contains("val busy get() = running != null"))
        assertFalse(audit.contains("while (round < StoryRecheck.MAX_ROUNDS)"))
        assertTrue(File(dir, "StoryWriterActivity.kt").readText().contains("a.note(which)"))
    }
}
