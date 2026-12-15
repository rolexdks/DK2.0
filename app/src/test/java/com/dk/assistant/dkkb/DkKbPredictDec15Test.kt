package com.dk.assistant.dkkb

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.dk.assistant.typewriter.TwPredict
import com.dk.assistant.typewriter.TwTranslit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 15 दिसंबर 2026 (मालिक: "English में भी सही शब्द सुझाए; लिख रहा है तो आगे का शब्द फटाफट - 'kya' के बाद 'kar raha hai',
 * 'th' लिखते ही आगे का"): पहले से भरे अगले-शब्द + 2 अक्षर तक की गलती का सुधार.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class DkKbPredictDec15Test {
    private val c get() = ApplicationProvider.getApplicationContext<Application>()
    private val p: TwPredict get() = DkWords.predict!!
    private val hl get() = DkWords.hinglish

    @Before fun load() { DkWords.reset(); DkWords.loadNow(c) }

    private fun en(before: String) = DkWords.suggestions(p, hl, "", before, autocorrect = true, english = true)

    @Test fun seedFileParses() {
        val s = TwPredict.parseSeed("# x\ni\tam\twill\n# ---- Hinglish\nkya\tkar\thai\n")
        assertEquals(2, s.size)
        assertEquals(Triple("i", listOf("am", "will"), false), s[0])
        assertEquals(Triple("kya", listOf("kar", "hai"), true), s[1])
    }

    @Test fun nextWordAppearsImmediatelyEnglish() {
        assertTrue(en("how ").contains("are"))
        assertTrue(en("thank ").first() == "you")
        assertTrue(en("good ").contains("morning"))
        assertEquals(3, DkWords.bar(en("i "), "", true).size)
    }

    @Test fun nextWordHinglishRomanInEnglishMode() {
        assertEquals("kar", en("kya ").first())
        assertEquals("raha", en("kya kar ").first())
        assertEquals("hai", en("kya kar raha ").first())
        // अधूरा: "kya k" -> "kar"
        assertEquals("kar", en("kya k").first())
    }

    @Test fun prefixCompletesFast() {
        val s = en("th")
        assertTrue(s.toString(), s.any { it in listOf("the", "that", "this", "they", "there") })
    }

    @Test fun englishMistakesGetCorrectWord() {
        assertTrue(en("becuase").toString(), en("becuase").contains("because"))
        assertTrue(en("recieve").toString(), en("recieve").contains("receive"))
        assertTrue(en("tommorow").toString(), en("tommorow").contains("tomorrow"))
        // ऑटो-करेक्ट बंद = नहीं
        assertTrue(DkWords.suggestions(p, hl, "", "becuase", autocorrect = false, english = true).none { it == "because" })
        // सही शब्द नहीं बिगड़ता
        assertTrue(p.close("hello").isEmpty())
    }

    @Test fun hinglishModeNextWordInDevanagari() {
        val dev = TwTranslit.word("kya")
        val after = DkWords.suggestions(p, hl, "", "$dev ", autocorrect = true, english = false)
        assertTrue(after.toString(), after.contains(TwTranslit.word("kar")))
        // रोमन "k" लिखा (पिछला क्या) -> कर सबसे पहले
        val part = DkWords.suggestions(p, hl, "k", "$dev k", autocorrect = true, english = false)
        assertEquals(TwTranslit.word("kar"), part.first())
    }

    @Test fun hinglishModeAlsoFixesEnglish() {
        val s = DkWords.suggestions(p, hl, "helo", "helo", autocorrect = true, english = false)
        assertTrue(s.toString(), s.contains("hello"))
    }

    @Test fun learnedStillWins() {
        p.learn("how", "zebra")
        p.learn("how", "zebra")
        assertEquals("zebra", en("how ").first())
        p.forget("zebra")
    }
}
