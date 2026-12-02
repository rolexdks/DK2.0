package com.dk.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 2 दिसंबर 2026: मालिक की पटकथा-नियमावली - पात्र-परिचय ऊपर, नरेशन/आवाज़-संकेत लेबल, मोरल बोली नहीं, ढांचा हर बार अलग */
class StoryScriptRulesTest {
    @Test fun scriptRulesOverrideAndOldKept() {
        val sys = StoryCraft.system(StoryPrompt.SYSTEM)
        assertTrue(sys.startsWith(StoryPrompt.SYSTEM))
        assertTrue(sys.indexOf("10. Owner's SCRIPT-WRITER rules") > sys.indexOf("9. Owner's rules"))
        listOf("पात्र-परिचय:", "नरेशन:", "(दूर रेल की सीटी)", "NO SPOKEN MORAL", "NOT A SINGLE ENGLISH WORD", "एक गाँव में रहता था",
            "police", "coincidence", "CHECK SILENTLY").forEach { assertTrue(it, sys.contains(it)) }
        val last = StoryPlan.request("x", 10, 4, 4)
        assertTrue(last.contains("NO spoken moral")); assertFalse(last.contains("one short powerful moral line"))
    }

    @Test fun genreAndIntroInFirstPart() {
        assertTrue(StoryCraft.genreExtra("").contains("खुद समझो"))
        assertTrue(StoryCraft.genreExtra("सामाजिक").contains("जादू/चमत्कार से हल नहीं"))
        assertTrue(StoryCraft.genreExtra("डरावनी").contains("असली इंसानी दुख"))
        assertTrue(StoryCraft.INTRO_EXTRA.contains("पात्र-परिचय")); assertTrue(StoryCraft.INTRO_EXTRA.contains("---"))
    }

    @Test fun castSplitFromFirstPart() {
        val t = "पात्र-परिचय:\n- रामदीन (62, बाबूजी): धीमा, कम बोलने वाला\n- सुगिया (58, माई): थकी पर हिम्मती\n---\nरामदीन (दबी आवाज़ में): मनीऑर्डर आया का?"
        val (cast, rest) = StoryCraft.splitCast(t)
        assertEquals("- रामदीन (62, बाबूजी): धीमा, कम बोलने वाला\n- सुगिया (58, माई): थकी पर हिम्मती", cast)
        assertTrue(rest.startsWith("रामदीन (दबी आवाज़ में)"))
        // --- न हो तब भी
        val (c2, r2) = StoryCraft.splitCast("पात्र-परिचय\n- गोलू (9, बेटा): शरारती\n\nनरेशन: सुबह की धूप आँगन में थी।")
        assertEquals("- गोलू (9, बेटा): शरारती", c2); assertTrue(r2.startsWith("नरेशन:"))
        // परिचय न हो = वैसा ही
        assertEquals("" to "रामू: चलो।", StoryCraft.splitCast("रामू: चलो।"))
    }

    @Test fun narrationAndCuesNotCountedAsDialogue() {
        assertTrue(StoryCraft.isNarration("नरेशन: रात हो गई थी।")); assertFalse(StoryCraft.isNarration("रामू (रोते हुए): माई।"))
        assertTrue(StoryCraft.isCue("(दूर रेल की सीटी)")); assertFalse(StoryCraft.isCue("(धीमे से) हाँ रे"))
        assertEquals("रात हो गई थी।", StoryCraft.stripNarr("नरेशन: रात हो गई थी।"))
        val narr = "नरेशन: गाँव में बहुत दिन से बारिश नहीं हुई थी और खेत की मिट्टी फट गई थी। लोग चुप थे।\nरामू: चलो।"
        assertTrue(StoryCraft.dialogueShare(narr) < 50)
        assertFalse(StoryCraft.names("नरेशन: रात।\nरामू (धीमे से): हाँ।\nरामू: चलो।").contains("नरेशन"))
        val v = StoryVoice.narratorOnly("नरेशन: रात थी।\n(दूर रेल की सीटी)\nरामू: चलो।")
        assertEquals(listOf("रात थी।", "रामू: चलो।"), v.map { it.text })
    }

    @Test fun freshProblemEndingAndNoVillainShape() {
        assertFalse(StoryCraft.SHAPES.any { it.contains("बेकसूर") })
        val p = StoryCraft.pick(emptyList(), 3)
        assertTrue(p.problem in StoryCraft.PROBLEMS); assertTrue(p.ending in StoryCraft.ENDINGS)
        val past = listOf(StoryCraft.Past("क", "", emptyList(), p.villain, p.shape, p.setting, 1, p.problem, p.ending))
        repeat(20) { s -> val q = StoryCraft.pick(past, s.toLong()); assertTrue(q.problem != p.problem && q.ending != p.ending) }
        val nv = StoryCraft.firstExtra(null, p.copy(shape = StoryCraft.NO_VILLAIN), emptyList())
        assertTrue(nv.contains("विलेन: कोई नहीं")); assertTrue(nv.contains(p.problem))
        assertEquals(past, StoryCraft.parse(StoryCraft.json(past)))
        assertTrue(StoryCraft.cliches("एक गाँव में रहता था एक किसान").isNotEmpty())
    }
}
