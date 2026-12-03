package com.dk.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 3 दिसंबर 2026, 1 बजे (मालिक: टेम्पलेट सिर्फ़ लंबाई, हर बार नया ढाँचा; सीख दृश्य से; वर्तनी; हिंदी + पूर्वी 80/20; "दोबारा जाँचो" हरा/लाल) */
class StoryRecheckTest {
    private val a = StoryOptions()

    @Test fun moralLineOffByDefault() {
        assertFalse(a.moralLine)
        assertTrue(a.rules().contains("MORAL LINE: OFF"))
        assertTrue(a.copy(moralLine = true).rules().contains("MORAL LINE: ON"))
        val last = StoryPlan.request("x", 10, 3, 3)
        assertTrue(last.contains(StoryOptions.MORAL_ASK))
        val off = a.adapt(last, 10)
        assertFalse(off.contains(StoryOptions.MORAL_ASK)); assertTrue(off.contains(StoryOptions.NO_MORAL_ASK))
        assertEquals(last, a.copy(moralLine = true).adapt(last, 10))
        val rw = StoryQuality.rewrite(null, listOf("राघव: एक।", "सीता: दो।"), 2, listOf("x"))
        assertTrue(a.adapt(rw, 10).contains(StoryOptions.NO_MORAL_END))
        assertTrue(a.reminder(3, 3).contains("NO \"Moral:\" line"))
        // Moral बंद = "no Moral: at the end" गलती नहीं
        val base = listOf(StoryCheck.Issue(false, "no Moral: at the end"))
        assertTrue(a.adjust(base, "राघव: चलो।", 3).none { it.text == "no Moral: at the end" })
        assertTrue(a.copy(moralLine = true).adjust(base, "राघव: चलो।", 3).any { it.text == "no Moral: at the end" })
        assertTrue(StoryOptions.fromJson(a.copy(moralLine = true).toJson()).moralLine)
        assertFalse(StoryOptions.fromJson("{}").moralLine)
        // Moral बंद = आख़िरी भाग बिना Moral भी स्वीकार
        val p1 = (1..40).joinToString("\n") { "राघव: चलो घर चलें $it।" }
        assertTrue(StoryAudit.acceptable(listOf(p1, p1), 2, p1 + "\nसीता: हाँ।", 300, moral = false))
        assertTrue(StoryHuman.RULES.contains("comes out of a scene or a dialogue"))
    }

    @Test fun spellingOneWay() {
        val parts = listOf("राघव: मज़दूरी दो।\nसीता: मज़दूरी कब मिलेगी?", "मोहन: मजदूरी नहीं मिली।")
        val u = StorySpell.unify(parts)
        assertEquals("मोहन: मज़दूरी नहीं मिली।", u[1]); assertEquals(parts[0], u[0])
        assertTrue(StorySpell.mixed(parts.joinToString("\n")).single().contains("मजदूरी"))
        // अर्थ बदलने वाले (राज/राज़) और ड़ नहीं छूते
        assertEquals(listOf("राज़ खुला। राजा का राज था।"), StorySpell.unify(listOf("राज़ खुला। राजा का राज था।")))
        assertEquals(listOf("पड़ा पड़ा पडा"), StorySpell.unify(listOf("पड़ा पड़ा पडा")))
        // उर्दू अक्षर
        assertEquals(listOf("د"), StorySpell.foreign("राघव: मज़د़ूरी दो।"))
        assertFalse(StorySpell.strip("मज़दूरीد").contains("د"))
        assertTrue(a.polish("राघव: पैसे दोد।").let { !it.contains("د") })
        assertTrue(a.adjust(emptyList(), "राघव: پैसे दो।", 2).any { it.severe && it.text.contains("another script") })
        assertTrue(StorySpell.broken("राघव: ा घर चलो।").isNotEmpty())
        assertTrue(StorySpell.broken("राघव: घर चलो।").isEmpty())
    }

    @Test fun easternToneLightAndConsistent() {
        val mix = a.copy(language = StoryOptions.LANG_MIX)
        assertTrue(StoryOpt.LANGS.first { it.id == StoryOptions.LANG_MIX }.label.contains("पूर्वी"))
        val r = mix.rules()
        listOf("ONLY THE EASTERN TONE, NOT THE BHOJPURI LANGUAGE", "NARRATION ONLY in simple Hindi", "काका, दादा, अरे भैया", "ONE WAY OF SPEAKING", "NO Marathi").forEach { assertTrue(it, r.contains(it)) }
        assertTrue(a.copy(language = StoryOptions.LANG_EAST).rules().contains("ONE WAY OF SPEAKING"))
        // नरेशन में पूर्वी शब्द
        assertTrue(mix.adjust(emptyList(), "नरेशन: ऊ काहे चुप था।\nराघव: चलो।", 2).any { it.text.contains("narration") })
        // नाम वाला "रामू काका" नरेशन में ठीक
        assertTrue(StoryDialect.narrationEast("नरेशन: रामू काका खेत गए।").isEmpty())
        // भारी भोजपुरी
        val heavy = "मोहन: हमनी के का भइल बा।"
        assertEquals(1, StoryDialect.heavyLines(heavy).size)
        assertTrue(mix.adjust(emptyList(), heavy, 2).any { it.text.contains("heavy Bhojpuri") })
        // बोली बदली: कहीं भारी, कहीं पूरी हिंदी
        val drift = listOf("मोहन: हमनी के का भइल बा।\nमोहन: मैं बाज़ार जा रहा हूँ।\nमोहन: तुम कहाँ हो।\nमोहन: खाना अच्छा है।\nमोहन: सब ठीक है।")
        assertEquals(listOf("मोहन"), StoryDialect.drift(drift))
        assertTrue(StoryVeteran.measure(drift, mix, 1, null).any { it.contains("बोली बदली") })
        // हल्का पूर्वी = ठीक
        assertTrue(StoryDialect.drift(listOf("मोहन: अरे भैया, चलो।\nमोहन: काका, सुनो।")).isEmpty())
    }

    @Test fun lightAndTargets() {
        val f = listOf(StoryRecheck.Finding("शब्द ठीक"), StoryRecheck.Finding("भाग 2: नरेशन के ढेर: 1", true, 2))
        assertEquals(StoryRecheck.Light.RED, StoryRecheck.light(emptyList(), f))
        assertEquals(StoryRecheck.Light.GREEN, StoryRecheck.light(emptyList(), f.take(1)))
        val p = listOf(StoryAudit.Problem(3, "अंत", "विलेन को सज़ा नहीं", ""), StoryAudit.Problem(0, "", "समय उलझा", ""))
        assertEquals(StoryRecheck.Light.RED, StoryRecheck.light(p, f.take(1)))
        assertEquals(listOf(2, 3), StoryRecheck.targets(-1, 4, p, f).sorted())
        assertEquals(listOf(2), StoryRecheck.targets(1, 4, p, f))
        assertEquals(listOf(4), StoryRecheck.targets(-1, 4, listOf(StoryAudit.Problem(0, "", "x", "")), emptyList()))
        val fl = StoryRecheck.problemsFor(3, p, f)
        assertTrue(fl.any { it.contains("सज़ा") } && fl.any { it.contains("समय") } && fl.none { it.contains("नरेशन") })
        val sum = StoryRecheck.summary(p, f)
        assertTrue(sum.contains("भाग 3") && sum.contains("विलेन") && sum.contains("भाग 2"))
        val req = StoryRecheck.rewriteRequest(a, null, listOf("राघव: एक।", "सीता: दो।", "मोहन: तीन।"), 2, listOf("नरेशन के ढेर"), 300)
        assertTrue(req.contains("Rewrite ONLY part 2 of 3") && req.contains("नरेशन के ढेर") && req.contains("No moral") || req.contains("Do not write any moral"))
        assertEquals(3, StoryRecheck.MAX_ROUNDS)
        assertNotEquals(StoryRecheck.GREEN, StoryRecheck.RED)
        assertTrue(StoryAudit.WHOLE_POINTS.contains("14.") && StoryAudit.WHOLE_POINTS.contains("Urdu"))
        assertTrue(StoryAudit.SYSTEM.contains("NOT a problem"))
    }

    @Test fun findingsCarryPartAndChars() {
        val parts = listOf("राघव: चलो...\nसीता: हाँ।", "मोहन: ठीक।")
        val f = StoryVeteran.findings(parts, a.copy(chars = 5), 1, null)
        assertTrue(f.any { it.bad && it.part == 1 && it.text.contains("...") })
        assertTrue(f.any { it.bad && it.text.contains("बोलने वाले किरदार: 3 (चुना: 5)") })
        assertTrue(StoryVeteran.partFindings(parts[0], 1, 2, 75, a, null, emptyList()).any { it.bad })
    }

    @Test fun everyStoryFreshShape() {
        val p1 = StoryCraft.pick(emptyList(), 1)
        assertTrue(p1.twist in StoryCraft.TWIST_KINDS)
        val past = listOf(StoryCraft.Past("पहली", "", emptyList(), p1.villain, p1.shape, p1.setting, 1, p1.problem, p1.ending, p1.hook, p1.twist, "पहली लाइन", "आख़िरी लाइन"))
        repeat(20) { s -> val q = StoryCraft.pick(past, s.toLong()); assertNotEquals(p1.hook, q.hook); assertNotEquals(p1.twist, q.twist) }
        assertEquals(past, StoryCraft.parse(StoryCraft.json(past)))
        val e = StoryCraft.firstExtra(null, p1, past)
        assertTrue(e.contains("पहली लाइन") && e.contains("आख़िरी लाइन") && e.contains("never start"))
        // हुक OFF / ट्विस्ट "कोई नहीं" = वो चुनाव नहीं भेजते
        val off = a.copy(hook = false, twist = StoryOpt.TWIST_NONE).pick(p1)
        assertEquals("", off.hook); assertEquals("", off.twist)
        assertFalse(StoryCraft.firstExtra(null, off, emptyList()).contains("शुरुआत:"))
        assertEquals("राघव: चलो।" to "सीता: हाँ।", StoryCraft.edgeLines(listOf("राघव: चलो।", "सीता: हाँ।\n\nMoral:\nसीख।")))
        assertTrue(StoryCraft.system(StoryPrompt.SYSTEM).contains("16. OWNER RULES FOR EVERY TEMPLATE"))
    }

    @Test fun customWordLengthApplied() {
        val c = a.copy(length = StoryOpt.CUSTOM, lengthCustom = "500 शब्द", minutes = 4)
        val r = c.adapt(StoryPlan.request("x", 4, 1, StoryPlan.parts(4)), 4)
        assertTrue(r.contains("Write about 500 Hindi words")); assertTrue(r.contains("लगभग 500 शब्द"))
    }

    @Test fun uiWired() {
        val dir = listOf("src/main/java/com/dk/assistant", "app/src/main/java/com/dk/assistant").map { File(it) }.first { it.exists() }
        val ui = File(dir, "StoryWriterActivity.kt").readText()
        listOf("\"आख़िर में अलग सीख (Moral:)\"", "moralLine = it == \"on\"", "paintAudit(", "StoryRecheck.REWRITE").forEach { assertTrue(it, ui.contains(it)) }
        assertFalse(ui.contains("\"सुधार लगाओ\""))
        assertTrue(File(dir, "StoryWriter.kt").readText().contains("unifySpelling()"))
    }
}
