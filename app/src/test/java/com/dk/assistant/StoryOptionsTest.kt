package com.dk.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 3 दिसंबर 2026: स्टोरी राइटर फ़ॉर्म की नई settings - हर चुनाव AI की माँग और code-जाँच सच में बदले */
class StoryOptionsTest {
    private fun src(n: String): String = listOf("src/main/java/com/dk/assistant/$n", "app/src/main/java/com/dk/assistant/$n").map { File(it) }.first { it.exists() }.readText()

    private val a = StoryOptions()
    private val b = StoryOptions(language = StoryOptions.LANG_EN, genre = "बदला", tone = "dark", ending = "cliff", ratio = "60", setting = "city", twist = "none",
        hook = false, emotionCue = false, chars = 4, length = "vshort", minutes = 1)

    @Test fun defaults_keep_old_behaviour() {
        assertEquals(StoryOptions.LANG_HI, a.language)
        assertEquals(80, a.dialogueTarget())
        assertTrue(a.hook); assertTrue(a.emotionCue)
        assertEquals("13+", a.audience)
        assertEquals(StoryPlan.words(10), a.approxWords())
        // 80/20 = पुरानी ratioNote
        val narr = (1..20).joinToString("\n") { "नरेशन: गाँव में धूप थी और खेत सूखे पड़े थे $it।" }
        assertEquals(StoryCraft.ratioNote(narr), a.ratioNote(narr))
        // पुरानी माँग वैसी ही (सिर्फ़ याद जुड़ती है)
        val r = StoryPlan.request("x", 10, 1, 4)
        assertEquals(r, a.adapt(r, 10))
        assertEquals(listOf(10, 15, 20, 25, 30), StoryPlan.LENGTHS)
    }

    @Test fun prompt_changes_with_every_selection() {
        val ra = a.rules(); val rb = b.rules()
        assertNotEquals(ra, rb)
        assertTrue(ra.contains("pure, simple Hindi"))
        listOf("100% English", "Genre: बदला", "dark", "Cliffhanger", "City", "Dialogue 60% / Narration 40%", "None - no twist", "exactly 4 named characters + narrator",
            "HOOK AT START: OFF", "EMOTION CUE: OFF", "about 150 words", "Teen 13+").forEach { assertTrue(it, rb.contains(it)) }
        assertTrue(ra.contains("Dialogue 80% / Narration 20%"))
        assertTrue(ra.contains("HOOK AT START: ON") && ra.contains("EMOTION CUE: ON"))
        // हर समूह अलग-अलग भी बदले
        listOf(a.copy(tone = "romantic"), a.copy(ending = "reunion"), a.copy(setting = "village"), a.copy(twist = "strong"), a.copy(ratio = "90"),
            a.copy(language = StoryOptions.LANG_MIX), a.copy(language = StoryOptions.LANG_BHO), a.copy(length = StoryOpt.EPIC, minutes = 25), a.copy(genre = "जासूसी"))
            .forEach { assertNotEquals(ra, it.rules()) }
        assertTrue(a.copy(ratio = "100").rules().contains("DIALOGUE ONLY"))
        assertTrue(a.copy(length = StoryOpt.EPIC).rules().contains("many short parts"))
    }

    @Test fun custom_text_goes_verbatim() {
        val c = a.copy(language = StoryOpt.CUSTOM, languageCustom = "अवधी मिक्स 70/30", genre = StoryOpt.CUSTOM, genreCustom = "पौराणिक कथा",
            tone = StoryOpt.CUSTOM, toneCustom = "हल्का पर गहरा", ending = StoryOpt.CUSTOM, endingCustom = "माँ-बेटे का मिलन स्टेशन पर",
            ratio = StoryOpt.CUSTOM, ratioCustom = "75/25", setting = StoryOpt.CUSTOM, settingCustom = "बनारस के घाट", twist = StoryOpt.CUSTOM, twistCustom = "चिट्ठी माँ ने लिखी थी",
            length = StoryOpt.CUSTOM, lengthCustom = "500 शब्द")
        val r = c.rules()
        listOf("अवधी मिक्स 70/30", "पौराणिक कथा", "हल्का पर गहरा", "माँ-बेटे का मिलन स्टेशन पर", "75/25", "बनारस के घाट", "चिट्ठी माँ ने लिखी थी", "500 शब्द", "about 500 words")
            .forEach { assertTrue(it, r.contains("\"$it\"") || r.contains(it)) }
        assertEquals(75, c.dialogueTarget())
        assertEquals("पौराणिक कथा", c.genreText())
        assertEquals(500, c.targetWords())
        assertTrue(c.reminder(3, 3).contains("माँ-बेटे का मिलन स्टेशन पर"))
        val p = c.pick(StoryCraft.Pick("पुराना", "v", "s", "h", ending = "पुराना अंत"))
        assertTrue(p.setting.contains("बनारस के घाट") && p.ending.contains("माँ-बेटे का मिलन"))
        assertEquals("पुराना", a.pick(StoryCraft.Pick("पुराना", "v", "s", "h")).setting)
    }

    @Test fun request_adapts_language_twist_hook_ending() {
        val r1 = StoryPlan.request("x", 10, 1, 3)
        val e = b.adapt(r1, 10)
        assertTrue(e.contains("English words") && !e.contains("Hindi words"))
        assertTrue(e.contains("\"Title: <title>\""))
        assertTrue(e.contains("Twists: 0."))
        assertFalse(e.contains("strong hook"))
        val last = b.adapt(StoryPlan.request("x", 10, 3, 3), 10)
        assertTrue(last.contains("Cliffhanger"))
        assertTrue(b.reminder(3, 3).contains("ENDING OVERRIDE"))
        assertTrue(a.copy(twist = "strong").adapt(r1, 10).contains("Twists: 2."))
        val rw = StoryQuality.rewrite(null, listOf("राघव: चलो।", "सीता: हाँ।"), 1, listOf("x"))
        assertTrue(a.copy(ratio = "60").adapt(rw, 10).contains("about 60% dialogue and 40% narration"))
        assertTrue(b.adapt(rw, 10).contains("100% English"))
    }

    @Test fun lengths_and_custom_parse() {
        assertEquals(listOf(150, 300, 750, 1500), StoryOpt.LENS.map { it.words })
        assertEquals(1, StoryPlan.parts(StoryOpt.LENS[0].minutes))
        assertTrue(StoryPlan.parts(StoryOpt.EPIC_LEN.minutes) >= 6)
        assertEquals(7 to null, StoryOpt.parseLength("7"))
        assertEquals(7 to null, StoryOpt.parseLength("७ मिनट"))
        assertEquals(4 to 500, StoryOpt.parseLength("500 शब्द"))
        assertEquals(7 to 1000, StoryOpt.parseLength("1000 words"))
        assertNull(StoryOpt.parseLength("abc"))
        assertNull(StoryOpt.parseLength("0"))
        assertEquals(1500, a.copy(length = "long", minutes = 11).approxWords())
    }

    @Test fun code_checks_follow_settings() {
        // 60/40 चुना: 75% संवाद ठीक नहीं (बहुत ज़्यादा), 80 वाले के लिए ठीक
        val mixed = (1..12).joinToString("\n") { "राघव (धीरे से): आज खेत पर चलना है भैया, बहुत काम पड़ा है $it।\nनरेशन: धूप तेज़ थी।" }
        val d = StoryCraft.dialogueShare(mixed)
        val base = StoryCheck.part(mixed, 2, 4, null, emptyList())
        val t60 = a.copy(ratio = "60").adjust(base, mixed, 2)
        if (d > 73) assertTrue(t60.any { it.severe && it.text.contains("60%") })
        val dlg = (1..30).joinToString("\n") { "राघव (गुस्से में): तुम कहाँ थे इतनी देर तक बताओ ज़रा $it?" }
        assertTrue(StoryCheck.part(dlg, 2, 4, null, emptyList()).any { it.severe && it.text.contains("almost no narration") })
        assertFalse(a.copy(ratio = "100").adjust(StoryCheck.part(dlg, 2, 4, null, emptyList()), dlg, 2).any { it.severe })
        // English: अंग्रेज़ी शब्द की गड़बड़ नहीं, पर हिन्दी लिपि = गड़बड़
        val en = (1..20).joinToString("\n") { "Ravi (angry): Where were you all night, tell me now $it?\nNarration: The rain kept falling." }
        val en0 = StoryCheck.part(en, 2, 4, null, emptyList())
        assertTrue(en0.any { it.text.contains("English words") })
        assertFalse(b.adjust(en0, en, 2).any { it.text.contains("English words") })
        val hi = (1..10).joinToString("\n") { "राघव (गुस्से में): चलो घर चलें, देर हो रही है $it।" } + "\n" + en
        assertTrue(b.adjust(StoryCheck.part(hi, 2, 4, null, emptyList()), hi, 2).any { it.severe && it.text.contains("100% simple English") })
        // मराठी शब्द कभी नहीं
        val mr = "राघव: मला माहित नाही, काय करू?"
        assertTrue(a.adjust(emptyList(), mr, 2).any { it.severe && it.text.contains("Marathi") })
        assertTrue(a.copy(language = StoryOptions.LANG_MIX).adjust(emptyList(), mr, 2).any { it.text.contains("Marathi") })
        // भाव-संकेत "हर डायलॉग में" = हर लाइन पर चाहिए; "ज़रूरत पर" (default) = बिना संकेत ठीक, पर हर लाइन पर = ज़्यादा; OFF = नहीं पूछो
        val plain = (1..6).joinToString("\n") { "राघव: चलो $it।" }
        assertTrue(a.copy(cueEvery = true).adjust(emptyList(), plain, 2).any { it.text.contains("emotion cue") })
        assertFalse(a.adjust(emptyList(), plain, 2).any { it.text.contains("emotion cue") })
        val cued = (1..8).joinToString("\n") { "राघव (गुस्से में): चलो $it।" }
        assertTrue(a.adjust(emptyList(), cued, 2).any { it.text.contains("almost every") })
        assertFalse(b.adjust(emptyList(), plain, 2).any { it.text.contains("emotion cue") })
        // भाग की शुरुआत डायलॉग से
        assertTrue(a.adjust(emptyList(), "नरेशन: सुबह हुई।\nराघव (खुश): चलो।", 2).any { it.text.contains("start with a dialogue") || it.text.contains("did not start") })
        // लंबी लाइन
        val long = "राघव (धीरे से): " + (1..35).joinToString(" ") { "शब्द" } + "।"
        assertTrue(a.adjust(emptyList(), long, 2).any { it.text.contains("split long") })
    }

    @Test fun polish_fixes_dots_and_cues() {
        assertEquals("राघव (गुस्से में): तुम कहाँ थे।", a.polish("राघव (गुस्से में): तुम कहाँ थे..."))
        assertEquals("Ravi: where were you.", b.polish("Ravi (angry): where were you…"))
        assertEquals("राघव: चलो।\nनरेशन (धीमे): रात थी।", a.copy(emotionCue = false).polish("राघव (खुश): चलो।\nनरेशन (धीमे): रात थी।"))
        assertEquals("राघव (खुश): चलो।", a.polish("राघव (खुश): चलो।"))
    }

    @Test fun json_round_trip_and_bad_json() {
        val c = b.copy(languageCustom = "x", toneCustom = "y \"quote\"", styles = listOf(StoryStyle.MYSTERY, StoryStyle.VILLAGE))
        assertEquals(c, StoryOptions.fromJson(c.toJson()))
        assertEquals(StoryOptions(), StoryOptions.fromJson(null))
        assertEquals(StoryOptions(), StoryOptions.fromJson("{टूटा"))
    }

    @Test fun english_labels_parse() {
        assertTrue(StoryCraft.isNarration("Narration: The rain kept falling."))
        val (cast, rest) = StoryCraft.splitCast("Characters:\n- Ravi (30, son): quiet\n---\nRavi (angry): Where?")
        assertTrue(cast.contains("Ravi"))
        assertTrue(rest.startsWith("Ravi (angry)"))
        assertEquals("Ravi: Go home. Mira: Yes.", StoryPlan.trimToSentence("Ravi: Go home. Mira: Yes. Then he"))
        assertEquals("Ravi", StoryCraft.names("Narration: x\nRavi (angry): Where?").first())
    }

    @Test fun lists_complete() {
        assertEquals(5, StoryOpt.LANGS.size)
        assertEquals(19, StoryOpt.ENDINGS.size)
        assertEquals(8, StoryOpt.TONES.size)
        assertEquals(listOf("60", "70", "80", "90", "100"), StoryOpt.RATIOS.map { it.first })
        assertEquals(4, StoryOpt.SETTINGS.size)
        assertEquals(3, StoryOpt.TWISTS.size)
        assertTrue(StoryOpt.GENRES_EXTRA.containsAll(listOf("भावनात्मक", "गाँव की ज़िंदगी", "सस्पेंस", "बदला", "दोस्ती", "अपराध", "सामाजिक मुद्दा", "कॉमेडी-ड्रामा", "प्रेरणादायक", "जासूसी")))
        assertEquals(listOf("सामाजिक", "पारिवारिक", "रहस्यमय", "जादुई", "डरावनी"), StoryCraft.GENRES)
    }

    @Test fun wired() {
        val w = src("StoryWriter.kt")
        listOf("opts.rules()", "opts.adapt(StoryPlan.request(", "opts.reminder(", "opts.adjust(StoryCheck.part(t, n, total, bible, parts), t, n)", "opts.polish(",
            "opts.ratioNote(", "opts.pick(StoryCraft.pick(", "StoryQuality.better(old, t2, k, total, bible, parts, opts)").forEach { assertTrue(it, w.contains(it)) }
        val ui = src("StoryWriterActivity.kt")
        listOf("StoryOpt.LANGS", "StoryOpt.GENRES_EXTRA", "StoryOpt.TONES", "StoryOpt.ENDINGS", "StoryOpt.RATIOS", "StoryOpt.SETTINGS", "StoryOpt.TWISTS",
            "\"शुरुआत में हुक\"", "\"डायलॉग में (भाव) संकेत\"", "\"हर डायलॉग में\"", "\"फ़ॉर्म रीसेट\"", "s.opts = opts", "putString(StoryOpt.PREF_KEY", "StoryOptions.fromJson(", "कहानी लिखो · ~\$w शब्द",
            "StoryOpt.parseLength(").forEach { assertTrue(it, ui.contains(it)) }
        assertTrue(ui.contains("genre, styles.toList())"))
    }
}
