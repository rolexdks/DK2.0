package com.dk.assistant.typewriter

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 9 दिसंबर 2026 (मालिक: पुराना कीबोर्ड हटाकर DK Typewriter Keyboard): पुराने कीबोर्ड के जो हिस्से नए में वैसे ही रखे
 * (Hinglish, सुझाव, ऑटो-करेक्ट, प्राइवेसी, क्लिपबोर्ड, बोलकर लिखना, इमोजी, मिटाना) - उनके पुराने test वैसे ही, बस नए नाम से.
 */
class TwPortedTest {
    @Test fun hinglishExampleSentence() {
        assertEquals("नमस्ते आप कैसे हैं?", TwTranslit.sentence("Namaste aap kaise hain?"))
    }

    @Test fun hinglishCommonWords() {
        assertEquals("मैं", TwTranslit.word("main"))
        assertEquals("है", TwTranslit.word("hai"))
        assertEquals("काम", TwTranslit.word("kaam"))
        assertEquals("कम", TwTranslit.word("kam"))
        assertEquals("क्या", TwTranslit.word("kya"))
    }

    @Test fun hinglishRuleBasedUnknownWord() {
        val r = TwTranslit.rule("kamal")
        assertEquals("कमल", r)
        assertEquals("भारत", TwTranslit.word("bharat"))
        // अंग्रेज़ी अक्षर के अलावा = वैसा ही
        assertEquals("123", TwTranslit.word("123"))
        assertEquals("", TwTranslit.word(""))
    }

    @Test fun hinglishKeepsPunctuationAndNumbers() {
        assertEquals("मैं 5 बजे आऊँगा!", TwTranslit.sentence("main 5 baje aaunga!"))
    }

    @Test fun hinglishDictionaryHasNoBrokenKeys() {
        TwTranslit.WORDS.forEach { (k, v) ->
            assertFalse("key में जगह: $k", k.contains(' '))
            assertTrue("बहुत छोटी key: $k", k.length >= 2)
            assertTrue("खाली मान: $k", v.isNotBlank())
        }
    }

    private fun pred() = TwPredict(listOf("the", "hello", "help", "helps", "thanks", "how", "are", "you", "keyboard", "message"))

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
        val w = TwPredict.parseList(f.readText())
        assertTrue(w.size > 400)
        assertTrue(f.length() < 1_000_000)
        assertEquals(w.size, w.distinct().size)
        assertTrue(w.all { it == it.trim() && !it.contains(' ') })
    }

    @Test fun passwordFieldsNeverLearnOrSuggest() {
        for (t in listOf(0x81, 0x91, 0xE1, 0x12)) {
            val f = TwPrivacy.field(t, 0)
            assertTrue("$t password", f.password)
            assertFalse(f.learn); assertFalse(f.suggest); assertFalse(f.autocorrect); assertFalse(f.network)
        }
        val normal = TwPrivacy.field(0x1 or TwPrivacy.FLAG_CAP_SENTENCES, 0)
        assertFalse(normal.password); assertTrue(normal.learn); assertTrue(normal.suggest); assertTrue(normal.autocorrect); assertTrue(normal.autoCap)
    }

    @Test fun incognitoEmailNumberFields() {
        val inc = TwPrivacy.field(0x1, TwPrivacy.IME_FLAG_NO_PERSONALIZED_LEARNING)
        assertFalse(inc.learn); assertTrue(inc.suggest)
        val email = TwPrivacy.field(0x21, 0)
        assertFalse(email.autocorrect); assertFalse(email.autoCap)
        val url = TwPrivacy.field(0x11, 2)
        assertFalse(url.autocorrect); assertEquals(2, url.action)
        val num = TwPrivacy.field(0x2, 0)
        assertTrue(num.numeric); assertFalse(num.learn)
        val phone = TwPrivacy.field(0x3, 0)
        assertTrue(phone.numeric)
        val noSug = TwPrivacy.field(0x1 or TwPrivacy.FLAG_NO_SUGGESTIONS, 0)
        assertFalse(noSug.autocorrect)
    }

    @Test fun enterAction() {
        assertEquals(4, TwPrivacy.field(0x1, 4).action)                          // send
        assertEquals(0, TwPrivacy.field(0x1, 4 or TwPrivacy.IME_FLAG_NO_ENTER_ACTION).action)
        assertEquals(0, TwPrivacy.field(0x1 or TwPrivacy.FLAG_MULTI_LINE, 1).action)
        assertTrue(TwPrivacy.field(0x1 or TwPrivacy.FLAG_MULTI_LINE, 0).multiLine)
    }

    @Test fun clipboardKeepsOnlySafeRecentItems() {
        var now = 1_000L
        val c = TwClip { now }
        c.add("hello world", false)
        c.add("secret", true)
        c.add("483920", false)                 // OTP
        c.add("Xk9#pq2Lm!", false)            // पासवर्ड जैसा
        assertEquals(listOf("hello world"), c.list())
        repeat(10) { c.add("item $it", false) }
        assertEquals(TwClip.MAX, c.list().size)
        assertEquals("item 9", c.list().first())
        now += TwClip.TTL_MS + 1
        assertTrue(c.list().isEmpty())
        assertFalse(TwClip.looksSecret("https://example.com/a?b=C1"))
    }

    @Test fun voiceTextSpacingAndDedupe() {
        assertEquals("Hello there", TwVoiceText.shape("hello there", TwLang.EN, ""))
        assertEquals(" how are you", TwVoiceText.shape("how are you", TwLang.EN, "hi"))
        assertEquals(" नमस्ते", TwVoiceText.shape("नमस्ते", TwLang.HI, "ok"))
        assertEquals("नमस्ते आप कैसे हैं", TwVoiceText.shape("namaste aap kaise hain", TwLang.HINGLISH, ""))
        assertEquals("", TwVoiceText.shape("   ", TwLang.EN, "x"))
        assertTrue(TwVoiceText.isDuplicate("hello", "Hello ", 300))
        assertFalse(TwVoiceText.isDuplicate("hello", "hello", 5000))
        assertFalse(TwVoiceText.isDuplicate(null, "hello", 0))
    }

    @Test fun emojiRecents() {
        var r = emptyList<String>()
        r = TwEmoji.pushRecent(r, "😀"); r = TwEmoji.pushRecent(r, "👍"); r = TwEmoji.pushRecent(r, "😀")
        assertEquals(listOf("😀", "👍"), r)
        assertEquals(r, TwEmoji.parseRecent(r.joinToString(" ")))
        assertTrue(TwEmoji.CATS.size >= 5 && TwEmoji.CATS.all { it.second.size >= 30 })
    }

    @Test fun deleteCountHandlesHindiAndEmoji() {
        assertEquals(0, TwText.deleteCount(""))
        assertEquals(1, TwText.deleteCount("abc"))
        assertEquals(1, TwText.deleteCount("नमस्ते"))
        assertEquals(2, TwText.deleteCount("a😀"))
        assertEquals("👍🏽".length, TwText.deleteCount("ok👍🏽"))
        assertEquals("👨‍👩‍👧".length, TwText.deleteCount("hi 👨‍👩‍👧"))
        assertEquals("🇮🇳".length, TwText.deleteCount("x🇮🇳"))
        assertEquals("❤️".length, TwText.deleteCount("❤️"))
    }
}
