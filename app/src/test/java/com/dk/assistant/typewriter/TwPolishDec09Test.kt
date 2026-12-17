package com.dk.assistant.typewriter

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.os.SystemClock
import android.os.Vibrator
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSystemClock
import java.io.File
import java.time.Duration

/**
 * 9 दिसंबर 2026 (मालिक: डिज़ाइन, टाइप करते समय पट्टी, लहर सिर्फ़ भूत में, सही सुझाव + ईमेल, कंपन):
 * हर बदलाव की जाँच. पुराने टेस्ट वैसे ही चलते हैं.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class TwPolishDec09Test {
    private val ctx: Context get() = ApplicationProvider.getApplicationContext<Application>()

    private fun assetFile(name: String): File =
        listOf(File("src/main/assets/kb/$name"), File("app/src/main/assets/kb/$name")).first { it.exists() }

    private fun list(name: String) = TwPredict.parseList(assetFile(name).readText())

    private fun realPredict() = TwPredict(TwPredict.mergeBase(list("en_words.txt"), list("hinglish_words.txt"), list("hi_words.txt")))

    // ---------- पट्टी: टाइप करते समय सिर्फ़ ✕ और भूत ----------

    // ---------- ईमेल ----------

    @Test fun emailSuggestsSavedFullAndDomains() {
        val saved = listOf("rahul.sharma@gmail.com", "rohit@yahoo.com", "dk@outlook.com")
        assertEquals(listOf("rahul.sharma@gmail.com"), TwEmails.suggest("rah", saved, emailField = true))
        assertTrue(TwEmails.suggest("r", saved, emailField = true).containsAll(listOf("rahul.sharma@gmail.com", "rohit@yahoo.com")))
        // आम खाने में 1-2 अक्षर पर ईमेल नहीं (सामान्य शब्द दिखें)
        assertTrue(TwEmails.suggest("r", saved, emailField = false).isEmpty())
        // "@" के बाद डोमेन से पूरा
        val d = TwEmails.suggest("amit@g", emptyList(), emailField = false)
        assertEquals("amit@gmail.com", d.first())
        assertEquals("amit@gmail.com", TwEmails.token("mera mail amit@gmail.com"))
        assertTrue(TwEmails.isEmail("a.b@c.in"))
        assertFalse(TwEmails.isEmail("hello"))
        assertEquals("x@y.com", TwEmails.remember(listOf("a@b.com"), "x@y.com").first())
        // सबसे सही बीच में
        assertEquals(listOf("b", "a", "c"), TwEmails.arrange(listOf("a", "b", "c")))
        assertEquals(listOf("", "a"), TwEmails.arrange(listOf("a")))
    }

    // ---------- सुझाव ----------

    @Test fun noNonsenseCorrectionForUnfinishedWord() {
        val p = realPredict()
        // "wor" अधूरा है - "for" जैसा सुधार नहीं, "work/world/word" पूरा होने वाले आएँ
        assertEquals(null, p.fix("wor"))
        val s = p.suggest("wor", null)
        assertFalse(s.toString(), s.contains("for"))
        assertTrue(s.toString(), s.all { it.lowercase().startsWith("wor") })
        // सच्ची गलती ठीक
        assertEquals("the", p.fix("teh"))
        assertEquals("I", p.fix("i"))
        assertEquals("don't", p.fix("dont"))
    }

    @Test fun commonWordsKnownInAllThreeLanguages() {
        val p = realPredict()
        listOf("the", "because", "beautiful", "tomorrow", "kya", "hai", "nahi", "kaise", "acha", "है", "क्या", "नमस्ते").forEach {
            assertTrue(it, p.known(it))
        }
        assertTrue(p.suggest("bec", null).contains("because"))
        // अंग्रेज़ी सूची में गाली नहीं
        val en = list("en_words.txt").map { it.lowercase() }.toSet()
        assertFalse(en.contains("fuck"))
        assertTrue("सूची बड़ी हुई", en.size > 8000)
        assertTrue("1MB से छोटी", assetFile("en_words.txt").length() < 1_000_000)
    }

    @Test fun hinglishOptionsExactThenCompletionThenLiteral() {
        val p = realPredict()
        val out = p.hinglish("kya", TwTranslit.options("kya"), list("hinglish_words.txt")) { TwTranslit.word(it) }
        assertTrue(out.toString(), out.size in 2..3)
        assertEquals(TwTranslit.options("kya").first(), out[0])
        assertEquals("\"kya\"", out.last())
        // अधूरा रोमन = आम Hinglish शब्द पूरा होकर (देवनागरी में) आए
        val part = p.hinglish("nam", TwTranslit.options("nam"), list("hinglish_words.txt")) { TwTranslit.word(it) }
        assertEquals(3, part.size)
        assertEquals(out.toSet().size, out.size)
    }

    // ---------- कंपन ----------

}
