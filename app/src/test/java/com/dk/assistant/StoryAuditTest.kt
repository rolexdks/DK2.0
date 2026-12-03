package com.dk.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 3 दिसंबर 2026 दोपहर (मालिक: veteran storyteller - लंबाई कभी कम नहीं, पूर्वी टोन, संकेत सिर्फ़ ज़रूरत पर, दोनों जाँच बटन) */
class StoryAuditTest {
    private val a = StoryOptions()

    @Test fun lengthNeverShort() {
        assertEquals(150, StoryPlan.SPEAK_WPM)
        assertEquals(140, StoryPlan.WORDS_PER_MIN)          // ContentWriter वाला पुराना वैसा ही
        mapOf(2 to 300, 3 to 450, 5 to 750, 10 to 1500, 20 to 3000, 30 to 4500).forEach { (m, w) -> assertEquals(w, StoryPlan.words(m)) }
        for (m in 1..60) {
            val t = StoryPlan.parts(m)
            assertTrue("$m मिनट: भाग x शब्द न्यूनतम से कम नहीं", t * StoryPlan.perPart(m, t) >= StoryPlan.words(m))
            assertTrue("$m मिनट: भाग 600 से बड़ा नहीं", StoryPlan.perPart(m, t) <= StoryVeteran.MAX_PART)
        }
        assertEquals(1, StoryPlan.parts(2)); assertEquals(1, StoryPlan.parts(3))
        assertEquals(1500, StoryVeteran.minWords(a, 10))
        assertEquals(300, StoryVeteran.minWords(a.copy(length = "short", minutes = 2), 2))
        assertEquals(1, StoryPlan.twists(5))
        assertTrue(StoryPlan.request("x", 10, 1, 3).contains("not fewer"))
    }

    @Test fun growPicksShortestAndAcceptsOnlyRealGrowth() {
        val short = (1..5).joinToString("\n") { "राघव: चलो घर चलें $it।" }
        val long = (1..60).joinToString("\n") { "राघव: चलो घर चलें, देर हो रही है $it।" }
        assertEquals(0, StoryVeteran.growTarget(listOf(short, long)))
        assertNull(StoryVeteran.growTarget(listOf(long + "\n" + long)))
        assertTrue(StoryVeteran.growRequest(null, listOf(short, long), 1, 500).contains("REAL new beats"))
        val more = short + "\n" + listOf("सीता (धीरे से): रुको, एक बात बतानी है।", "राघव: जल्दी बोलो, अंधेरा हो रहा है।", "सीता: आज मंडी में मोहन काका मिले थे।",
            "राघव: क्या कहा उन्होंने?", "सीता: बोले कि खेत का पैसा अभी नहीं मिलेगा।", "राघव (चिंता में): फिर बिटिया की फीस कैसे भरेंगे?",
            "सीता: कल सुबह बैंक चलकर पूछते हैं।", "राघव: ठीक है, पहले खाना खा लो।", "सीता: तुम भी आओ, रोटी ठंडी हो जाएगी।").joinToString("\n")
        assertTrue(StoryVeteran.grown(short, more, 1, 2, null, listOf(short), a))
        assertFalse(StoryVeteran.grown(short, short, 1, 2, null, listOf(short), a))
        assertFalse(StoryVeteran.grown(short, "", 1, 2, null, listOf(short), a))
    }

    @Test fun codeMeasures() {
        val parts = listOf(
            "राघव (गुस्से में): लालटेन कहाँ है?\nसीता: मुझे नहीं पता।\nनरेशन: रात थी।\nनरेशन: हवा चली।\nनरेशन: कुत्ते भौंके।\nराघव: मेहनत का फल मीठा होता है...",
            "सीता: सुनो।\nराघव: बोलो।",
            "राघव: लालटेन मिल गई।\nसीता: अच्छा हुआ।",
        )
        assertEquals(1, StoryVeteran.narrationBlocks(parts[0]))
        assertEquals(listOf("मेहनत का फल मीठा होता है"), StoryVeteran.banned(parts[0]))
        assertEquals(1, StoryVeteran.trailing(parts[0]))
        assertEquals(1 to 3, StoryVeteran.cueShare(parts[0]))
        val c = StoryVeteran.dialogueCounts(parts, listOf("राघव", "सीता", "मोहन"))
        assertEquals(0, c["मोहन"]); assertTrue(c["राघव"]!! >= 2)
        val spots = StoryVeteran.coreSpots(parts, "लालटेन")
        assertNotNull(spots); assertTrue(spots!!.first); assertTrue(spots.third)
        val bible = StoryBible("t", "", "", listOf(CharProfile("राघव"), CharProfile("मोहन")), emptyList(), emptyList(), core = "लालटेन")
        val m = StoryVeteran.measure(parts, a, 10, bible)
        assertTrue(m.first().contains("कम है"))
        assertTrue(m.any { it.contains("मोहन") })
        assertTrue(m.any { it.contains("मना किए") })
        val p = StoryVeteran.measurePart(parts[0], 1, 3, 500, a, bible, emptyList())
        assertTrue(p.first().contains("कम"))
        assertTrue(p.any { it.contains("नरेशन के ढेर") })
    }

    @Test fun cueOnlyWhereNeeded() {
        val r = a.rules()
        assertTrue(r.contains("ONLY WHERE NEEDED")); assertTrue(r.contains("NOT before every line"))
        assertTrue(a.copy(cueEvery = true).rules().contains("ON (every line)"))
        assertTrue(a.copy(emotionCue = false).rules().contains("EMOTION CUE: OFF"))
        assertTrue(a.reminder(1, 3).contains("only where the voice artist needs it"))
        val back = StoryOptions.fromJson(a.copy(cueEvery = true).toJson())
        assertTrue(back.cueEvery)
        assertFalse(StoryOptions.fromJson("{\"emotionCue\":true}").cueEvery)
        val clich = (1..6).joinToString("\n") { "राघव: भगवान के घर देर है, अंधेर नहीं $it।" }
        assertTrue(a.adjust(emptyList(), clich, 2).any { it.text.contains("banned cliché") })
    }

    @Test fun easternTone() {
        val e = a.copy(language = StoryOptions.LANG_EAST)
        assertTrue(e.hindiFamily)
        assertTrue(StoryOpt.LANGS.any { it.id == StoryOptions.LANG_EAST && it.label.contains("पूर्वी") })
        val r = e.rules()
        listOf("eastern UP, Bihar and Jharkhand", "काहे", "बबुआ", "NOT full Bhojpuri").forEach { assertTrue(it, r.contains(it)) }
        assertTrue(e.reminder(1, 2).contains("eastern UP-Bihar-Jharkhand"))
        assertTrue(e.adjust(emptyList(), "राघव: मला माहित नाही, काय करू?", 2).any { it.text.contains("Marathi") })
        assertTrue(a.rules().contains("NOT bookish"))
    }

    @Test fun styleAutoAndRule15() {
        assertTrue(StoryStyle.extra(emptyList()).contains("AUTO"))
        val sys = StoryCraft.system(StoryPrompt.SYSTEM)
        assertTrue(sys.contains("15. VETERAN STORYTELLER RULES"))
        assertTrue(sys.contains("150 spoken words per minute"))
        assertTrue(sys.contains("FORM CHOICE WINS"))
        assertTrue(sys.contains("DARKEST"))
    }

    @Test fun plannerKeys() {
        assertTrue(StoryPlanner.SYSTEM.contains("\"title_core\""))
        assertTrue(StoryPlanner.SYSTEM.contains("\"darkest\""))
        val b = StoryBible.parse("""{"characters":[{"name":"राघव","condition":"अनपढ़ - पढ़ नहीं सकता"}],"beats":["a"],"title_core":"लालटेन","darkest":"घर बिक गया"}""", 1)!!
        assertEquals("लालटेन", b.core); assertEquals("घर बिक गया", b.darkest)
        assertEquals("अनपढ़ - पढ़ नहीं सकता", b.characters[0].condition)
        assertTrue(b.brief().contains("Title core")); assertTrue(b.brief().contains("पढ़ नहीं सकता"))
        val back = StoryBible.parse(b.toJson(), 1)!!
        assertEquals("लालटेन", back.core)
    }

    @Test fun auditParse() {
        val raw = """{"previous":[{"problem":"भाग 1 छोटा","fixed":true}],"problems":[{"part":2,"where":"बीच","what":"मोहन गायब","why":"अंत नहीं दिखा"}],"no_problem":false}
<<<भाग 2>>>
मोहन: मैं लौट आया।
<<<अंत>>>"""
        val r = StoryAudit.parse(raw, 3)
        assertEquals(1, r.problems.size); assertEquals(2, r.problems[0].part)
        assertEquals("भाग 1 छोटा" to true, r.previous[0])
        assertEquals("मोहन: मैं लौट आया।", r.fixed[2])
        val txt = r.text(listOf("कुल शब्द: 100"))
        assertTrue(txt.contains("ठीक हुई")); assertTrue(txt.contains("मोहन गायब")); assertTrue(txt.contains(StoryRecheck.REWRITE))
        val none = StoryAudit.parse("""{"previous":[],"problems":[],"no_problem":true,"weakest":"भाग 2 का अंत"}""", 3)
        assertTrue(none.none); assertTrue(none.text(emptyList()).contains(StoryAudit.NONE))
        assertTrue(StoryAudit.parse("बेकार", 3).problems.isEmpty())
        assertTrue(StoryAudit.parse("<<<भाग 9>>>\nx\n<<<अंत>>>", 3).fixed.isEmpty())
        assertTrue(StoryAudit.SYSTEM.contains("NEVER invent a fake problem"))
        assertTrue(StoryAudit.WHOLE_POINTS.contains("9."))
    }

    @Test fun auditFixNeverShortens() {
        val p1 = (1..40).joinToString("\n") { "राघव: चलो घर चलें $it।" }
        val parts = listOf(p1, p1)
        assertFalse(StoryAudit.acceptable(parts, 1, "राघव: चलो।", 300))
        assertTrue(StoryAudit.acceptable(parts, 1, p1 + "\nसीता: हाँ।", 300))
        assertFalse(StoryAudit.acceptable(parts, 3, p1, 300))
        assertFalse(StoryAudit.acceptable(parts, 2, p1, 300))      // आख़िरी भाग में Moral नहीं
    }

    @Test fun uiWired() {
        val dir = listOf("src/main/java/com/dk/assistant", "app/src/main/java/com/dk/assistant").map { File(it) }.first { it.exists() }
        val ui = File(dir, "StoryWriterActivity.kt").readText()
        listOf("StoryRecheck.CHECK", "StoryRecheck.WHOLE", "StoryRecheck.REWRITE", "backgroundTintList", "StoryAuditSession.tap(", "StoryAuditSession.listener", "AUTO_STYLE", "\"ज़रूरत पर\"", "लक्ष्य \${StoryVeteran.minWords(")
            .forEach { assertTrue(it, ui.contains(it)) }
        val w = File(dir, "StoryWriter.kt").readText()
        assertTrue(w.contains("ensureLength(ai, g)"))
    }
}
