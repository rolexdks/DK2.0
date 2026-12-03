package com.dk.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 3 दिसंबर 2026 सुबह (मालिक): STORY QUALITY & SELF-REVIEW RULES - नियम 14, A-K जाँच, 3 राउंड, code से पकड़ */
class StoryReviewTest {
    private fun src(n: String): String = listOf("src/main/java/com/dk/assistant/$n", "app/src/main/java/com/dk/assistant/$n").map { File(it) }.first { it.exists() }.readText()

    @Test fun rule14AddedLastAndOldKept() {
        val sys = StoryCraft.system(StoryPrompt.SYSTEM)
        assertTrue(sys.startsWith(StoryPrompt.SYSTEM))
        assertTrue(sys.indexOf("14. STORY QUALITY & SELF-REVIEW RULES") > sys.indexOf("13. OWNER'S STORY FIX RULES"))
        listOf("13. OWNER'S STORY FIX RULES", "12. DKAI ADVANCED STORY SYSTEM", "SHOW, DON'T SUMMARISE", "NO STORY JUMPS", "NO MARATHI", "अपने बूढ़े माँ-बाप",
            "A. Theme", "K. Language", "up to 3 rounds", "no audit notes", "STRONG VILLAIN", "काका, दादा, अरे भैया")
            .forEach { assertTrue(it, sys.contains(it)) }
        listOf("A. THEME", "B. PROMISE vs PAYOFF", "D. MISSING SCENES", "F. VOICE", "J. ENDING", "K. LANGUAGE", "\"issues\"").forEach { assertTrue(it, StoryQuality.SYSTEM.contains(it)) }
        listOf("\"theme\"", "\"central_question\"", "\"objects\"", "\"villain\"", "\"twist\"", "\"clues\"").forEach { assertTrue(it, StoryPlanner.SYSTEM.contains(it)) }
        assertEquals(3, StoryReview.ROUNDS)
        val w = src("StoryWriter.kt")
        assertTrue(w.contains("1..StoryReview.ROUNDS") && w.contains("finalCheck(ai, g)"))
    }

    @Test fun planKeepsNewFields() {
        val raw = """{"title":"छोटी सी भूल","characters":[{"name":"रामू"}],"beats":["a","b"],"theme":"एक छोटी भूल","central_question":"संदूक किसका?",
            "objects":["संदूक - रामू का - कोठरी में"],"villain":"महाजन","twist":"डायरी"}"""
        val b = StoryBible.parse(raw, 2)!!
        assertEquals("एक छोटी भूल", b.theme); assertEquals("संदूक किसका?", b.question); assertEquals(1, b.objects.size)
        assertEquals("महाजन", b.villain); assertEquals("डायरी", b.twist)
        val br = b.brief()
        assertTrue(br.contains("Central question") && br.contains("KEY OBJECTS") && br.contains("Villain") && br.contains("Twist"))
        val again = StoryBible.parse(b.toJson(), 2)!!
        assertEquals(b.theme, again.theme); assertEquals(b.objects, again.objects)
        // पुरानी योजना (नए खाने नहीं) अब भी चले
        assertEquals("", StoryBible.parse("""{"characters":[{"name":"रामू"}],"beats":["a"]}""", 1)!!.theme)
    }

    @Test fun codeCatchesMarathiSummaryNarratorAndRepeats() {
        assertEquals(listOf("आहे", "मला"), StoryReview.marathi("रामू (डरते हुए): मला पता आहे।"))
        assertTrue(StoryReview.marathi("मलाई खा लो, भैया।").isEmpty())
        assertTrue(StoryReview.summaries("नरेशन: और फिर एक नई सुबह आई।").isNotEmpty())
        assertEquals(1, StoryReview.narratorInDialogue("रामू (गुस्से में): रामू ने कहा कि वह नहीं जाएगा।\nसीता (धीरे): चलो।").size)
        assertTrue(StoryReview.narratorInDialogue("रामू (गुस्से में): मुखिया ने कहा था, रुको।").isEmpty())
        assertEquals(1, StoryReview.beatRepeats(listOf("नरेशन: बाहर बस हवा चल रही थी।", "नरेशन: बाहर बस हवा चल रही थी।")).size)
        val p = StoryCheck.part("रामू (डरते हुए): मला पता आहे।", 2, 4, null, emptyList())
        assertTrue(p.any { it.text.contains("Marathi") })
    }

    @Test fun genderAgreementFixed() {
        assertEquals("वो अपने बूढ़े माँ-बाप को छोड़ गया।", StoryReview.grammar("वो अपनी बूढ़े माँ-बाप को छोड़ गया।"))
        assertEquals("अपनी बूढ़ी माँ।", StoryReview.grammar("अपनी बूढ़ी माँ।"))
        assertEquals("गीता (रोते हुए): अपने भाई को देखो।", StoryOptions().polish("गीता (रोते हुए): अपनी भाई को देखो।"))
    }
}
