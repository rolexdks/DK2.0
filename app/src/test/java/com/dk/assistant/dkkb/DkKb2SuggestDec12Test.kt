package com.dk.assistant.dkkb

import android.app.Application
import android.os.Looper
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.widget.EditText
import androidx.test.core.app.ApplicationProvider
import com.dk.assistant.typewriter.TwPredict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * 12 दिसंबर 2026 (मालिक: "KB2 में लिखते समय ऊपर सही शब्द का सुझाव आए - ऑटो-करेक्ट, लिखा हुआ ही नहीं;
 * सब-मिटाओ और 👻 रहें; अक्षर का साइज़ 200% तक").
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class DkKb2SuggestDec12Test {
    private val c get() = ApplicationProvider.getApplicationContext<Application>()
    private val edit by lazy { EditText(c) }
    private var ic: InputConnection? = null
    private var info = EditorInfo()

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun host(type: Int = android.text.InputType.TYPE_CLASS_TEXT): DkPhotoHost {
        DkWords.loadNow(c)
        edit.inputType = type
        info = EditorInfo()
        ic = edit.onCreateInputConnection(info)
        val h = DkPhotoHost(c, object : DkPhotoHost.Ime {
            override fun ic() = ic
            override fun info() = info
            override fun pickIme() = Unit
        })
        val a = Robolectric.buildActivity(android.app.Activity::class.java).setup().get()
        a.setContentView(h)
        val dm = c.resources.displayMetrics
        repeat(2) {
            h.measure(View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(dm.heightPixels, View.MeasureSpec.AT_MOST))
            h.layout(0, 0, h.measuredWidth, h.measuredHeight)
        }
        idle()
        return h
    }

    private fun tap(h: DkPhotoHost, label: String) {
        val k = h.kb.keys.first { it.key.label == label }
        k.press(); k.release(fire = true); idle()
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(400))
    }

    private fun type(h: DkPhotoHost, s: String) { for (ch in s) tap(h, ch.toString()) }

    @Test fun wordHelpers() {
        assertEquals("wor", DkWords.currentWord("hello wor"))
        assertEquals("", DkWords.currentWord("hello "))
        assertEquals("hello", DkWords.prevWord("hello wor", 3))
        assertEquals("hello", DkWords.prevWord("hello ", 0))
        assertNull(DkWords.prevWord("", 0))
    }

    @Test fun suggestionsAreCompletionsAndCorrectionNotTypedWord() {
        val p = TwPredict(listOf("the", "hello", "help", "helmet", "world", "work", "word"))
        val s = DkWords.suggestions(p, emptyList(), "", "hel", autocorrect = true, english = true)
        assertTrue(s.isNotEmpty() && s.size <= 3)
        assertFalse("लिखा ही नहीं", "hel" in s)
        assertTrue(s.all { it.startsWith("hel") })
        // गलती: "teh" -> "the" सबसे पहले
        assertEquals("the", DkWords.suggestions(p, emptyList(), "", "teh", autocorrect = true, english = true).first())
        // ऑटो-करेक्ट बंद = सुधार नहीं
        assertFalse("the" in DkWords.suggestions(p, emptyList(), "", "teh", autocorrect = false, english = true))
        // शब्द पूरा (स्पेस) = अगला शब्द (सीखा हुआ)
        p.learn("hello", "world")
        assertEquals("world", DkWords.suggestions(p, emptyList(), "", "hello ", autocorrect = true, english = true).first())
        assertTrue(DkWords.suggestions(null, emptyList(), "", "hel", autocorrect = true, english = true).isEmpty())
    }

    @Test fun tappingSuggestionReplacesWordWithSpace() {
        val h = host()
        type(h, "hel")
        val kb = h.kb
        assertEquals(View.VISIBLE, kb.sugBar.visibility)
        // 14 दिसंबर 2026 (मालिक: पहला खाना = "लिखा हुआ" उद्धरण में): अनुमान वाला पहला खाना चुनो
        assertEquals("\"hel\"", kb.sugViews[0].text.toString())
        val pick = kb.sugViews.first { it.text.isNotEmpty() && !it.text.startsWith("\"") }
        val w = pick.text.toString()
        assertTrue(w.lowercase().startsWith("hel"))
        pick.performClick(); idle()
        assertEquals("$w ", edit.text.toString())
    }

    @Test fun spaceAutoCorrectsSureMistake() {
        val h = host()
        type(h, "teh")
        tap(h, " ")
        assertEquals("the ", edit.text.toString().lowercase())
    }

    @Test fun passwordFieldShowsNoSuggestions() {
        val h = host(android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD)
        type(h, "hel")
        assertEquals(View.INVISIBLE, h.kb.sugBar.visibility)
        assertTrue(h.kb.suggestions.isEmpty())
        assertEquals("•••", h.kb.typed.text.toString())
    }

    @Test fun letterSizeGoesTo200() {
        val P = com.dk.assistant.dk2kb.Dk2Prefs
        assertEquals(200, P.LETTER_MAX)
        P.p(c).edit().putInt(P.LETTER, 200).commit()
        assertEquals(200, P.letter(c))
        P.p(c).edit().putInt(P.LETTER, 500).commit()
        assertEquals(200, P.letter(c))
        P.p(c).edit().clear().commit()
    }
}
