package com.dk.assistant.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 9 दिसंबर 2026: DK Voice Keyboard - Android के बिना जाँचने लायक सब हिस्से */
class DkKeyboardTest {
    // ---------------- Hinglish -> हिंदी
    @Test fun hinglishExampleSentence() {
        assertEquals("नमस्ते आप कैसे हैं?", Translit.sentence("Namaste aap kaise hain?"))
    }

    @Test fun hinglishCommonWords() {
        assertEquals("मैं", Translit.word("main"))
        assertEquals("है", Translit.word("hai"))
        assertEquals("काम", Translit.word("kaam"))
        assertEquals("कम", Translit.word("kam"))
        assertEquals("क्या", Translit.word("kya"))
    }

    @Test fun hinglishRuleBasedUnknownWord() {
        val r = Translit.rule("kamal")
        assertEquals("कमल", r)
        assertEquals("भारत", Translit.word("bharat"))
        // अंग्रेज़ी अक्षर के अलावा = वैसा ही
        assertEquals("123", Translit.word("123"))
        assertEquals("", Translit.word(""))
    }

    @Test fun hinglishKeepsPunctuationAndNumbers() {
        assertEquals("मैं 5 बजे आऊँगा!", Translit.sentence("main 5 baje aaunga!"))
    }

    @Test fun hinglishDictionaryHasNoBrokenKeys() {
        Translit.WORDS.forEach { (k, v) ->
            assertFalse("key में जगह: $k", k.contains(' '))
            assertTrue("बहुत छोटी key: $k", k.length >= 2)
            assertTrue("खाली मान: $k", v.isNotBlank())
        }
    }

    // ---------------- लेआउट
    @Test fun englishLayoutHasAllLetters() {
        val letters = KbLayouts.rows(KbLang.EN, Page.LETTERS, false).flatten().filter { !it.special }.map { it.label }
        ('a'..'z').forEach { assertTrue("$it नहीं", it.toString() in letters) }
        val upper = KbLayouts.rows(KbLang.EN, Page.LETTERS, true).flatten().filter { !it.special }.map { it.label }
        assertTrue("Q" in upper && "M" in upper)
    }

    @Test fun everyPageHasDeleteAndSpecialKeys() {
        for (l in KbLang.values()) for (p in Page.values()) {
            val k = KbLayouts.rows(l, p, false).flatten()
            assertTrue("$l $p ⌫", k.any { it.code == Codes.DELETE })
            assertTrue("$l $p ⏎", k.any { it.code == Codes.ENTER })
            assertTrue("$l $p space", k.any { it.code == Codes.SPACE })
        }
        val letters = KbLayouts.rows(KbLang.EN, Page.LETTERS, false).flatten()
        assertTrue(letters.any { it.code == Codes.SHIFT } && letters.any { it.code == Codes.SYMBOLS } && letters.any { it.code == Codes.LANG })
    }

    @Test fun hindiLayoutHasVowelsMatrasConsonants() {
        val all = (KbLayouts.rows(KbLang.HI, Page.LETTERS, false) + KbLayouts.rows(KbLang.HI, Page.LETTERS, true)).flatten().map { it.label }
        listOf("अ", "आ", "इ", "ए", "ओ", "क", "ख", "ग", "म", "र", "स", "ह", "ा", "ि", "ी", "े", "ो", "ं", "्").forEach { assertTrue("$it नहीं", it in all) }
        assertTrue(KbLayouts.bottom(KbLang.HI, Page.LETTERS).any { it.label == "।" })
    }

    @Test fun longPressAlternates() {
        val e = KbLayouts.english(false).flatten().first { it.label == "e" }
        assertTrue("3" in e.alts && "é" in e.alts)
        val r = KbLayouts.english(false).flatten().first { it.label == "r" }
        assertTrue("₹" in r.alts)
    }

    @Test fun symbolsAndPhonePages() {
        val s = KbLayouts.rows(KbLang.EN, Page.SYMBOLS, false).flatten().map { it.label }
        listOf("1", "0", "@", "#", "₹", "?", "!").forEach { assertTrue(it in s) }
        val ph = KbLayouts.phone().flatten().map { it.label }
        (0..9).forEach { assertTrue("$it" in ph) }
    }

    // ---------------- भाषा
    @Test fun languageCycleAndSubtype() {
        assertEquals(KbLang.HI, KbLang.next(KbLang.EN, KbLang.DEFAULT_ON))
        assertEquals(KbLang.EN, KbLang.next(KbLang.HINGLISH, KbLang.DEFAULT_ON))
        assertEquals(KbLang.HINGLISH, KbLang.fromSubtype("dk=hinglish,AsciiCapable", "hi-Latn"))
        assertEquals(KbLang.HI, KbLang.fromSubtype("dk=hi", "hi-IN"))
        assertEquals(KbLang.EN, KbLang.fromSubtype("", "en_IN"))
        assertEquals(listOf(KbLang.EN, KbLang.HI), KbLang.parse("en,hi,xx"))
        assertEquals(KbLang.DEFAULT_ON, KbLang.parse(""))
    }

    // ---------------- सुझाव / ऑटो-करेक्ट
    private fun pred() = KbPredict(listOf("the", "hello", "help", "helps", "thanks", "how", "are", "you", "keyboard", "message"))

    @Test fun prefixSuggestions() {
        val p = pred()
        val s = p.suggest("hel", null)
        assertTrue(s.contains("hello") && s.contains("help"))
        assertEquals("Hello", p.suggest("Hel", null).first { it.startsWith("Hel") && it.length == 5 && it != "Helps" })
    }

    @Test fun autocorrectOneTypo() {
        val p = pred()
        assertEquals("hello", p.correction("hrllo"))   // पास वाला बटन
        assertEquals("the", p.correction("teh"))       // उलटे अक्षर
        assertEquals("Keyboard", p.correction("Keybaord"))
        assertNull(p.correction("hello"))             // सही शब्द नहीं बदलता
        assertNull(p.correction("iPhone"))            // ब्रांड / नाम नहीं
        assertNull(p.correction("zzqx"))              // पक्का न हो = कुछ नहीं
        assertEquals("I", p.correction("i"))
        assertEquals("don't", p.correction("dont"))
        assertEquals("I'm", p.correction("im"))
    }

    @Test fun learnsPersonalWordsAndNextWord() {
        val p = pred()
        assertNull(p.correction("rolexdks"))
        p.learn(null, "rolexdks")
        assertTrue(p.known("rolexdks"))
        p.learn("good", "morning"); p.learn("good", "morning"); p.learn("good", "night")
        assertEquals("morning", p.next("good").first())
        assertEquals("morning", p.suggest("", "good").first())
        val saved = p.export()
        val q = pred(); q.import(saved)
        assertTrue(q.known("rolexdks"))
        assertEquals("morning", q.next("Good").first())
        q.forget("morning")
        assertFalse(q.next("good").contains("morning"))
        q.clear()
        assertEquals(0, q.userCount)
    }

    @Test fun learnIgnoresNumbersAndJunk() {
        val p = pred()
        p.learn(null, "123456"); p.learn(null, "a"); p.learn(null, "abc123")
        assertEquals(0, p.userCount)
    }

    @Test fun englishWordListAsset() {
        val f = listOf(File("src/main/assets/kb/en_words.txt"), File("app/src/main/assets/kb/en_words.txt")).first { it.exists() }
        val w = KbPredict.parseList(f.readText())
        assertTrue(w.size > 400)
        assertTrue(f.length() < 1_000_000)
        assertEquals(w.size, w.distinct().size)
        assertTrue(w.all { it == it.trim() && !it.contains(' ') })
    }

    // ---------------- प्राइवेसी
    @Test fun passwordFieldsNeverLearnOrSuggest() {
        for (t in listOf(0x81, 0x91, 0xE1, 0x12)) {
            val f = KbPrivacy.field(t, 0)
            assertTrue("$t password", f.password)
            assertFalse(f.learn); assertFalse(f.suggest); assertFalse(f.autocorrect); assertFalse(f.network)
        }
        val normal = KbPrivacy.field(0x1 or KbPrivacy.FLAG_CAP_SENTENCES, 0)
        assertFalse(normal.password); assertTrue(normal.learn); assertTrue(normal.suggest); assertTrue(normal.autocorrect); assertTrue(normal.autoCap)
    }

    @Test fun incognitoEmailNumberFields() {
        val inc = KbPrivacy.field(0x1, KbPrivacy.IME_FLAG_NO_PERSONALIZED_LEARNING)
        assertFalse(inc.learn); assertTrue(inc.suggest)
        val email = KbPrivacy.field(0x21, 0)
        assertFalse(email.autocorrect); assertFalse(email.autoCap)
        val url = KbPrivacy.field(0x11, 2)
        assertFalse(url.autocorrect); assertEquals(2, url.action)
        val num = KbPrivacy.field(0x2, 0)
        assertTrue(num.numeric); assertFalse(num.learn)
        val phone = KbPrivacy.field(0x3, 0)
        assertTrue(phone.numeric)
        val noSug = KbPrivacy.field(0x1 or KbPrivacy.FLAG_NO_SUGGESTIONS, 0)
        assertFalse(noSug.autocorrect)
    }

    @Test fun enterAction() {
        assertEquals(4, KbPrivacy.field(0x1, 4).action)                          // send
        assertEquals(0, KbPrivacy.field(0x1, 4 or KbPrivacy.IME_FLAG_NO_ENTER_ACTION).action)
        assertEquals(0, KbPrivacy.field(0x1 or KbPrivacy.FLAG_MULTI_LINE, 1).action)
        assertTrue(KbPrivacy.field(0x1 or KbPrivacy.FLAG_MULTI_LINE, 0).multiLine)
    }

    // ---------------- क्लिपबोर्ड
    @Test fun clipboardKeepsOnlySafeRecentItems() {
        var now = 1_000L
        val c = KbClip { now }
        c.add("hello world", false)
        c.add("secret", true)
        c.add("483920", false)                 // OTP
        c.add("Xk9#pq2Lm!", false)            // पासवर्ड जैसा
        assertEquals(listOf("hello world"), c.list())
        repeat(10) { c.add("item $it", false) }
        assertEquals(KbClip.MAX, c.list().size)
        assertEquals("item 9", c.list().first())
        now += KbClip.TTL_MS + 1
        assertTrue(c.list().isEmpty())
        assertFalse(KbClip.looksSecret("https://example.com/a?b=C1"))
    }

    // ---------------- बोलकर लिखना
    @Test fun voiceTextSpacingAndDedupe() {
        assertEquals("Hello there", KbVoiceText.shape("hello there", KbLang.EN, ""))
        assertEquals(" how are you", KbVoiceText.shape("how are you", KbLang.EN, "hi"))
        assertEquals(" नमस्ते", KbVoiceText.shape("नमस्ते", KbLang.HI, "ok"))
        assertEquals("नमस्ते आप कैसे हैं", KbVoiceText.shape("namaste aap kaise hain", KbLang.HINGLISH, ""))
        assertEquals("", KbVoiceText.shape("   ", KbLang.EN, "x"))
        assertTrue(KbVoiceText.isDuplicate("hello", "Hello ", 300))
        assertFalse(KbVoiceText.isDuplicate("hello", "hello", 5000))
        assertFalse(KbVoiceText.isDuplicate(null, "hello", 0))
    }

    // ---------------- थीम
    @Test fun themeSaveLoadRoundTrip() {
        val t = KbTheme.preset(KbTheme.FUTURE).copy(radiusDp = 14f, height = 1.2f, photo = true, blur = 12, dim = 0.6f, font = "mono", focusX = 0.3f)
        assertEquals(t, KbTheme.load(t.save()))
        assertEquals(KbTheme(), KbTheme.load(null))
        val bad = KbTheme.load("height=9\nradiusDp=-4\nfont=comic\nbg=#zz")
        assertEquals(1.35f, bad.height); assertEquals(0f, bad.radiusDp); assertEquals("normal", bad.font)
    }

    @Test fun defaultThemeIsDkDarkAndReadable() {
        val t = KbTheme()
        assertEquals(KbTheme.DK, t.preset)
        assertEquals(0xFF0B1020.toInt(), t.bg)
        assertEquals(0xFF22D3EE.toInt(), t.accent)
        assertEquals(0xFFA855F7.toInt(), t.accent2)
        KbTheme.PRESETS.forEach { assertTrue("${it.preset} पढ़ने लायक नहीं", KbTheme.contrast(it.text, it.key) >= 7.0) }
        assertEquals(5, KbTheme.PRESETS.size)
        assertEquals(0xFF112233.toInt(), KbTheme.color("#112233"))
        assertNull(KbTheme.color("blue"))
    }

    // ---------------- टूलबार
    @Test fun toolbarOrderToggleSave() {
        var tb = KbToolbar()
        assertEquals(KbTool.values().toList(), tb.shown)
        tb = tb.toggle(KbTool.EMOJI, false).move(KbTool.SETTINGS, -10)
        assertEquals(KbTool.SETTINGS, tb.order.first())
        assertFalse(KbTool.EMOJI in tb.shown)
        val back = KbToolbar.load(tb.save())
        assertEquals(tb, back)
        // नया / अनजान id = अनदेखा, छूटा = आख़िर में
        val partial = KbToolbar.load("mic,-tr,zzz")
        assertEquals(KbTool.MIC, partial.order.first())
        assertFalse(KbTool.TRANSLATE in partial.shown)
        assertEquals(KbTool.values().size, partial.order.size)
    }

    // ---------------- इमोजी
    @Test fun emojiRecents() {
        var r = emptyList<String>()
        r = KbEmoji.pushRecent(r, "😀"); r = KbEmoji.pushRecent(r, "👍"); r = KbEmoji.pushRecent(r, "😀")
        assertEquals(listOf("😀", "👍"), r)
        assertEquals(r, KbEmoji.parseRecent(r.joinToString(" ")))
        assertTrue(KbEmoji.CATS.size >= 5 && KbEmoji.CATS.all { it.second.size >= 30 })
    }

    // ---------------- अनुवाद (DK ट्रांसलेटर से)
    @Test fun translateRouteIsHonest() {
        assertEquals(KbTranslate.Route.ONLINE, KbTranslate.route(true, true, false, "hi", "en"))
        assertEquals(KbTranslate.Route.NONE, KbTranslate.route(true, false, false, "hi", "en"))
        assertEquals(KbTranslate.Route.OFFLINE, KbTranslate.route(false, false, true, "hi", "mr"))
        // अंग्रेज़ी ऑफ़लाइन मॉडल में नहीं (IndicTrans2 indic-indic)
        assertEquals(KbTranslate.Route.NONE, KbTranslate.route(false, true, true, "hi", "en"))
        assertTrue(KbTranslate.whyNot(false, true, false, "hi", "en").contains("key"))
        assertTrue(KbTranslate.whyNot(true, false, false, "hi", "en").contains("इंटरनेट"))
    }

    @Test fun translateUsesDkTranslatorLanguagesAndRules() {
        assertEquals("hi", KbTranslate.LANGS.first())
        assertTrue(KbTranslate.LANGS.containsAll(listOf("en", "mr", "ta", "te", "bn", "gu", "pa", "kn", "ml", "ur")))
        val sys = KbTranslate.system("hi", "en")
        assertTrue(sys.startsWith(com.dk.assistant.translate.TrPrompt.CORE))
        assertTrue(sys.contains("Hindi") && sys.contains("English") && sys.contains("ONLY"))
        assertEquals("Hello, how are you?", KbTranslate.clean("Translation: \"Hello, how are you?\""))
        assertEquals("hi", KbTranslate.detect("main ghar ja raha hoon"))
        assertEquals("hi", KbTranslate.detect("मैं घर जा रहा हूँ"))
        assertEquals("en", KbTranslate.detect("I am going home"))
    }

    // ---------------- फ़ोटो
    @Test fun blurAndCrop() {
        val w = 10; val h = 10
        val px = IntArray(w * h) { if (it == 55) 0xFFFFFFFF.toInt() else 0xFF000000.toInt() }
        val b = KbBlur.blur(px, w, h, 2)
        assertNotEquals(px[54], b[54])           // पास वाला पिक्सल भी थोड़ा रोशन
        assertTrue((b[55] and 0xFF) < 255)
        assertEquals(px.toList(), KbBlur.blur(px, w, h, 0).toList())
        val c = KbBlur.crop(1000, 1000, 400, 100, 0.5f, 0.5f, 1f)
        assertEquals(1000, c[2] - c[0]); assertEquals(250, c[3] - c[1]); assertEquals(375, c[1])
        val z = KbBlur.crop(1000, 1000, 400, 100, 0f, 0f, 2f)
        assertEquals(0, z[0]); assertEquals(500, z[2])
    }

    @Test fun deleteCountHandlesHindiAndEmoji() {
        assertEquals(0, KbText.deleteCount(""))
        assertEquals(1, KbText.deleteCount("abc"))
        assertEquals(1, KbText.deleteCount("नमस्ते"))
        assertEquals(2, KbText.deleteCount("a😀"))
        assertEquals("👍🏽".length, KbText.deleteCount("ok👍🏽"))
        assertEquals("👨‍👩‍👧".length, KbText.deleteCount("hi 👨‍👩‍👧"))
        assertEquals("🇮🇳".length, KbText.deleteCount("x🇮🇳"))
        assertEquals("❤️".length, KbText.deleteCount("❤️"))
    }
}
