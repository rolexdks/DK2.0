package com.dk.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 2 दिसंबर 2026 रात: DKAI STORY WRITER – ADVANCED (शैली, योजना, code-जाँच, आख़िरी जाँच, Moral:) */
class StoryEngineTest {
    private fun src(n: String): String = listOf("src/main/java/com/dk/assistant/$n", "app/src/main/java/com/dk/assistant/$n").map { File(it) }.first { it.exists() }.readText()

    private val planJson = """
        यह रही योजना:
        {"title":"सूखे कुएँ का कर्ज़","hook":"रात में कुएँ से आती आवाज़","timeline":"3 महीने: पहला महीना - शक; दूसरा - नुकसान; तीसरा - सच",
         "characters":[{"name":"राघव","age":"45","family":"बड़ा भाई","money":"मध्यम","nature":"चालाक","flaws":"लालच","wants":"ज़्यादा मुनाफ़ा","fears":"बदनामी","change":"नुकसान देखकर पछतावा","purpose":"गलती करने वाला"},
                       {"name":"मोहन","age":"38","family":"छोटा भाई","nature":"सीधा","purpose":"बेकसूर, जिस पर शक जाता है"},
                       {"name":"गौरी","age":"40","family":"राघव की पत्नी","purpose":"गलत फ़ैसले पर सवाल उठाती है"}],
         "mistakes":[{"who":"राघव","what":"अनाज में मिलावट","keywords":["मिलावट","कंकड़"],"consequence":"गाँव के बच्चे बीमार, सच खुला","redemption":"सबसे माफ़ी, नुकसान भरा"}],
         "beats":["कुएँ की आवाज़","मिलावट का शक","नुकसान","सच","सुधार"],
         "turning_point":"गौरी बोरी खोलती है","climax":"राघव सबके सामने","resolution":"नुकसान भरा","moral":"मुनाफ़ा भरोसे से बड़ा नहीं"}
        बस।
    """.trimIndent()

    @Test fun styles_single_mixed_and_max() {
        assertEquals(12, StoryStyle.values().size)
        assertTrue(StoryStyle.values().map { it.hi }.containsAll(listOf("ग्रामीण पारिवारिक भावनात्मक", "रहस्य और सस्पेंस", "नैतिक शिक्षा", "गरीब परिवार का संघर्ष")))
        assertTrue(StoryStyle.extra(emptyList()).contains("not chosen"))
        assertTrue(StoryStyle.extra(listOf(StoryStyle.MYSTERY)).contains("रहस्य और सस्पेंस"))
        val mix = StoryStyle.extra(listOf(StoryStyle.POVERTY, StoryStyle.JUSTICE))
        assertTrue(mix.contains("blend") && mix.contains("गरीब परिवार का संघर्ष") && mix.contains("सामाजिक अन्याय और इंसाफ"))
        val p = StoryStyle.parse("MYSTERY,TRAGEDY,MYSTERY,BROTHERS,VILLAGE,xyz")
        assertEquals(listOf(StoryStyle.MYSTERY, StoryStyle.TRAGEDY, StoryStyle.BROTHERS), p)
        assertEquals(p, StoryStyle.parse(StoryStyle.encode(p)))
    }

    @Test fun plan_parse_fit_and_fallback() {
        val b = StoryBible.parse(planJson, 5)
        assertNotNull(b); b!!
        assertEquals(listOf("राघव", "मोहन", "गौरी"), b.names())
        assertEquals("राघव", b.mistakes.single().who)
        assertEquals(listOf("मिलावट", "कंकड़"), b.mistakes.single().keywords)
        assertEquals("सच", b.beat(4)); assertEquals("", b.beat(9))
        // कम/ज़्यादा भाग -> ठीक total
        assertEquals(7, StoryBible.parse(planJson, 7)!!.beats.size)
        val three = StoryBible.parse(planJson, 3)!!
        assertEquals(3, three.beats.size); assertTrue(three.beats[2].contains("नुकसान") && three.beats[2].contains("सुधार"))
        // टूटा/खाली JSON = null (पुराना तरीका)
        assertNull(StoryBible.parse("माफ़ करें, योजना नहीं बना सका", 4))
        assertNull(StoryBible.parse("{\"title\":\"x\",\"characters\":[]}", 4))
        assertNull(StoryBible.parse("{टूटा", 4))
        // JSON में दोबारा बदलकर भी वही
        assertEquals(b.names(), StoryBible.parse(b.toJson(), 5)!!.names())
    }

    @Test fun brief_has_profiles_ledger_timeline_beats() {
        val br = StoryBible.parse(planJson, 5)!!.brief()
        listOf("STORY PLAN", "राघव (45, बड़ा भाई)", "MISTAKE LEDGER", "never give it to anyone else", "अनाज में मिलावट", "सबसे माफ़ी",
            "Timeline: 3 महीने", "PART-BY-PART", "5. सुधार", "Moral idea").forEach { assertTrue(it, br.contains(it)) }
    }

    @Test fun planner_request() {
        val r = StoryPlanner.request("गाँव का कुआँ", 10, 4, 5, "सामाजिक", listOf(StoryStyle.MYSTERY, StoryStyle.VILLAGE), "", "")
        assertTrue(r.contains("कुल भाग (beats): 4") && r.contains("ठीक 5") && r.contains("रहस्य और सस्पेंस") && r.contains("exactly 4 beats"))
        assertTrue(StoryPlanner.SYSTEM.contains("\"mistakes\"") && StoryPlanner.SYSTEM.contains("redemption") && StoryPlanner.SYSTEM.contains("purpose"))
    }

    @Test fun window_keeps_first_and_last_four() {
        assertEquals(setOf(0, 1, 2, 3, 4), StoryWindow.keep(5))
        assertEquals(setOf(0, 5, 6, 7, 8), StoryWindow.keep(9))
        val parts = (1..9).map { "भाग $it की कहानी। आख़िरी लाइन $it।" }
        val (u, m) = StoryWindow.summary(parts, StoryWindow.keep(9), StoryBible.parse(planJson, 9))!!
        assertTrue(u.contains("Parts 2-5") && u.contains("भाग 2: मिलावट का शक") && u.contains("आख़िरी लाइन 5"))
        assertTrue(m.contains("2 से 5"))
        assertNull(StoryWindow.summary(parts.take(4), StoryWindow.keep(4), null))
    }

    @Test fun moral_split_format_and_weak() {
        val (st, mo) = StoryMoral.split("नरेशन: दीया बुझ गया।\nसमाप्त\n\n**मोरल:** इंसान जमीन छोड़ सकता है, पर संस्कार न दे तो सबसे बड़ी विरासत देने में असफल रहा।")
        assertEquals("नरेशन: दीया बुझ गया।", st)
        assertTrue(mo.startsWith("इंसान जमीन"))
        val f = StoryMoral.format(st, mo)
        assertTrue(f.endsWith("Moral:\n$mo")); assertTrue(f.contains("\n\nMoral:\n"))
        assertEquals("x।" to "", StoryMoral.split("x।"))
        // बीच के भाग से हटे
        assertEquals("रामू: चलो।", StoryMoral.stripFromMiddle("रामू: चलो।\nसीख: सच बोलो।"))
        // "शिक्षा-मित्र" जैसी लाइन moral नहीं
        assertEquals("", StoryMoral.split("शिक्षा-मित्र आए।").second)
        assertTrue(StoryMoral.weak("लालच मत करो।"))
        assertTrue(StoryMoral.weak(""))
        assertFalse(StoryMoral.weak("इंसान अपने बच्चों के लिए जमीन-जायदाद छोड़ सकता है, लेकिन अच्छे संस्कार न दे तो सबसे बड़ी विरासत देने में असफल रहा।"))
        assertTrue(StoryMoral.isHead("Moral") && StoryMoral.isHead("सीख") && !StoryMoral.isHead("रामू"))
        assertTrue(StoryMoral.request(null, "शीर्षक", "अंत।").contains("\"Moral:\""))
    }

    @Test fun misattribution_found_but_doubt_and_doer_ok() {
        val b = StoryBible.parse(planJson, 5)!!
        assertTrue(StoryCheck.misattributed("मोहन (रोते हुए): मेरी गलती है, मिलावट मैंने की थी।", b).isNotEmpty())
        assertTrue(StoryCheck.misattributed("गौरी (धीमे से): मोहन ने ही अनाज में मिलावट की है।", b).isNotEmpty())
        assertTrue(StoryCheck.misattributed("राघव (सिर झुकाकर): मेरी गलती है, मिलावट मैंने की थी।", b).isEmpty())
        assertTrue(StoryCheck.misattributed("मोहन (गुस्से में): मैंने मिलावट नहीं की!", b).isEmpty())
        assertTrue(StoryCheck.misattributed("गौरी: क्या मोहन ने मिलावट की?", b).isEmpty())
        assertTrue(StoryCheck.misattributed("गौरी: मोहन ने मिलावट नहीं की, राघव ने की।", b).isEmpty())
    }

    @Test fun part_check_ratio_english_strangers_moral() {
        val b = StoryBible.parse(planJson, 5)!!
        val narr = (1..40).joinToString("\n") { "नरेशन: गाँव में धूप थी और खेत सूखे पड़े थे, लोग चुपचाप अपने काम में लगे थे $it।" } + "\nराघव: चलो।"
        val i1 = StoryCheck.part(narr, 2, 5, b, emptyList())
        assertTrue(i1.any { it.severe && it.text.contains("too much narration") })
        val dlg = (1..40).joinToString("\n") { "राघव (गुस्से में): आज तो हिसाब होकर रहेगा, मोहन, बोरी खोलो $it।" }
        assertTrue(StoryCheck.part(dlg, 2, 5, b, emptyList()).any { it.severe && it.text.contains("almost no narration") })
        assertTrue(StoryCheck.part("राघव: ok sorry please thanks boss।", 2, 5, b, emptyList()).any { it.severe && it.text.contains("English") })
        assertTrue(StoryCheck.latin("Moral:\nसीख।").isEmpty())
        assertTrue(StoryCheck.part("सुरेश: मैं आ गया।", 2, 5, b, emptyList()).any { !it.severe && it.text.contains("सुरेश") })
        assertTrue(StoryCheck.part("राघव: चलो।\nMoral:\nसीख।", 2, 5, b, emptyList()).any { it.text.contains("middle part") })
        assertTrue(StoryCheck.part("राघव: चलो।", 5, 5, b, emptyList()).any { it.text.contains("no Moral") })
        assertTrue(StoryCheck.strangers("Moral: सीख यह है।", b).isEmpty())
        assertTrue(StoryCheck.score(listOf(StoryCheck.Issue(true, "a"))) > StoryCheck.score(listOf(StoryCheck.Issue(false, "a"), StoryCheck.Issue(false, "b"))))
    }

    @Test fun whole_story_findings() {
        val b = StoryBible.parse(planJson, 2)!!
        val f = StoryCheck.whole(listOf("राघव: चलो बाज़ार।", "राघव: हो गया।"), b)
        assertTrue(f.any { it.contains("गौरी") && it.contains("आए ही नहीं") })
        assertTrue(f.any { it.contains("3 महीने") })
        val g = StoryCheck.whole(listOf("मोहन: सुनो।", "गौरी: मोहन ने ही मिलावट की।"), b)
        assertTrue(g.any { it.startsWith("भाग 2:") })
        assertTrue(g.any { it.contains("परिणाम/सुधार") })
        val fx = StoryQuality.codeFixes(g, 2)
        assertTrue(fx.any { it.part == 2 })
    }

    @Test fun quality_parse_pick_rewrite_better() {
        val fx = StoryQuality.parse("""ठीक {"issues":[{"part":2,"problem":"नाम गलत","fix":"ठीक करो"},{"part":9,"problem":"x","fix":"y"},{"part":2,"problem":"समय","fix":"दिखाओ"},{"part":1,"problem":"हुक","fix":"तेज़"},{"part":3,"problem":"z","fix":"z"}]}""", 4)
        assertEquals(listOf(2, 2, 1, 3), fx.map { it.part })
        val pk = StoryQuality.pick(fx)
        assertEquals(listOf(2, 1), pk.keys.toList()); assertEquals(2, pk[2]!!.size)
        assertTrue(StoryQuality.parse("नहीं", 4).isEmpty())
        val parts = listOf("राघव: एक।", "मोहन: दो।", "गौरी: तीन।\n\nMoral:\nसीख।")
        val rw = StoryQuality.rewrite(null, parts, 2, listOf("समय दिखाओ"))
        assertTrue(rw.contains("[भाग 1") && rw.contains("[भाग 3") && rw.contains("Rewrite ONLY part 2 of 3") && rw.contains("Do not write any moral"))
        assertTrue(StoryQuality.rewrite(null, parts, 3, listOf("x")).contains("\"Moral:\""))
        val long = (1..30).joinToString("\n") { "नरेशन: शाम ढल रही थी।\nराघव (धीमे): सुनो, आज कुछ बताना है $it।" }
        assertFalse(StoryQuality.better(long, "छोटा।", 2, 3, null, parts))
        assertFalse(StoryQuality.better(long, long, 3, 3, null, parts))
        assertTrue(StoryQuality.better(long, long, 2, 3, null, parts))
        assertTrue(StoryQuality.SYSTEM.contains("\"issues\""))
        assertTrue(StoryQuality.story(List(3) { "क".repeat(30000) }).length < 70000)
    }

    @Test fun rules_and_wiring() {
        val sys = StoryCraft.system(StoryPrompt.SYSTEM)
        listOf("12. DKAI ADVANCED STORY SYSTEM", "NARRATION 20-30% / DIALOGUE 70-80%", "MISTAKE → CONSEQUENCE → REDEMPTION", "exactly \"Moral:\"", "ORIGINALITY",
            "NO SPOKEN MORAL", "NOT A SINGLE ENGLISH WORD").forEach { assertTrue(it, sys.contains(it)) }
        val last = StoryPlan.request("x", 10, 4, 4)
        assertTrue(last.contains("\\\"Moral:\\\"") || last.contains("\"Moral:\""))
        val w = src("StoryWriter.kt")
        listOf("StoryBible.parse(out.text, total)", "StoryCheck.part(t, n, total, bible, parts)", "finalCheck(ai, g)", "ensureMoral(ai, t)",
            "StoryWindow.keep(parts.size)", "StoryMoral.stripFromMiddle(t)").forEach { assertTrue(it, w.contains(it)) }
        assertTrue(src("StoryWriterActivity.kt").contains("genre, styles.toList())"))
        assertTrue(src("StoryVoice.kt").contains("StoryMoral.HEAD"))
        assertEquals("कहानी की सीख।", StoryVoice.narratorOnly("Moral:\nसच की कीमत।").first().text)
    }
}
