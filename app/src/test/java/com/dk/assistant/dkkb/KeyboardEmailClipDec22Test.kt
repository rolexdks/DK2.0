package com.dk.assistant.dkkb

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.os.Looper
import android.text.InputType
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.widget.EditText
import androidx.test.core.app.ApplicationProvider
import com.dk.assistant.typewriter.TwClip
import com.dk.assistant.typewriter.TwLang
import com.dk.assistant.typewriter.TwPrefs
import com.dk.assistant.typewriter.TwTranslit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

/**
 * 22 दिसंबर 2026 (मालिक: "ईमेल के कुछ अक्षर पर पूरा ईमेल; सुझाव पूरा दिखे, लंबा हो तो छोटे अक्षर; पासवर्ड खाने में सेव पासवर्ड;
 * हिंदी के 3-4 सुझाव; 📋 बटन - सारी कॉपी, पिन = 7 दिन, बाकी 24 घंटे, पहला बड़ा फिर छोटे-छोटे").
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class KeyboardEmailClipDec22Test {
    private val c get() = ApplicationProvider.getApplicationContext<Application>()
    private val edit by lazy { EditText(c) }
    private var ic: InputConnection? = null
    private var info = EditorInfo()

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()
    private fun src(name: String) = listOf(File("src/main/java/com/dk/assistant/$name"), File("app/src/main/java/com/dk/assistant/$name")).first { it.exists() }.readText()
    private fun res(name: String) = listOf(File("src/main/res/$name"), File("app/src/main/res/$name")).first { it.exists() }.readText()

    private fun host(type: Int = InputType.TYPE_CLASS_TEXT): DkPhotoHost {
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
        h.check()
        idle()
        return h
    }

    private fun relayout(h: DkPhotoHost) {
        val dm = c.resources.displayMetrics
        h.measure(View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(dm.heightPixels, View.MeasureSpec.AT_MOST))
        h.layout(0, 0, h.measuredWidth, h.measuredHeight)
    }

    // ---------------------------------------------------------------- ईमेल

    @Test fun emailFieldShowsFullSavedEmailAndReplacesToken() {
        val h = host(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS)
        h.savedEmails = listOf("rolexdks@gmail.com", "dhiraj.singh@outlook.com")
        assertTrue(h.emailField())
        ic!!.commitText("ro", 1)
        h.refreshTyped()
        assertTrue(h.kb.suggestions.toString(), h.kb.suggestions.contains("rolexdks@gmail.com"))
        h.onSuggestion("rolexdks@gmail.com"); idle()
        assertEquals("टुकड़ा पूरे ईमेल से बदला, पीछे स्पेस नहीं", "rolexdks@gmail.com", edit.text.toString())
    }

    @Test fun emptyEmailFieldListsSavedEmails() {
        val h = host(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS)
        h.savedEmails = listOf("a.one@gmail.com", "b.two@yahoo.com")
        h.refreshTyped()
        assertEquals(View.VISIBLE, h.kb.sugBar.visibility)
        assertTrue(h.kb.suggestions.containsAll(listOf("a.one@gmail.com", "b.two@yahoo.com")))
    }

    @Test fun normalFieldAtSignGivesEmailsAndDomains() {
        val h = host()
        h.savedEmails = listOf("rolexdks@gmail.com")
        ic!!.commitText("mail me at rolexdks@", 1)
        h.refreshTyped()
        assertTrue(h.kb.suggestions.toString(), h.kb.suggestions.contains("rolexdks@gmail.com"))
        h.onSuggestion("rolexdks@gmail.com"); idle()
        assertEquals("mail me at rolexdks@gmail.com ", edit.text.toString())
    }

    @Test fun typedEmailRememberedWhenFieldChanges() {
        val h = host(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS)
        ic!!.commitText("new.person@example.com", 1)
        h.refreshTyped()
        info = EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT }
        h.check()
        assertTrue(TwPrefs.emails(c).contains("new.person@example.com"))
    }

    @Test fun emailNotShownInPasswordField() {
        val h = host(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        h.savedEmails = listOf("rolexdks@gmail.com")
        assertTrue(h.emailSuggestions("ro").isEmpty())
    }

    // ---------------------------------------------------------------- पूरा सुझाव, छोटे अक्षर

    @Test fun fitShrinksLongWordsButNotShortOnes() {
        assertEquals(16f, DkKbFit.sugSp(100f, 200f), 0f)
        assertEquals(12.5f, DkKbFit.sugSp(250f, 200f), 0f)
        assertEquals(DkKbFit.SUG_MIN_SP, DkKbFit.sugSp(5000f, 100f), 0f)
        assertEquals(1f, DkKbFit.sugWeight("hello"), 0f)
        assertTrue(DkKbFit.sugWeight("rolexdks@gmail.com") > 1f)
        assertEquals(3f, DkKbFit.sugWeight("x".repeat(80)), 0f)
    }

    @Test fun suggestionViewsNeverEllipsize() {
        val h = host()
        for (v in h.kb.sugViews + h.kb.sugMore) assertEquals(null, v.ellipsize)
        val view = src("dkkb/DKTypewriterKeyboardView.kt")
        assertTrue(view.contains("DkKbFit.sugSp(") && view.contains("DkKbFit.sugWeight("))
    }

    // ---------------------------------------------------------------- पासवर्ड (फ़ोन का Autofill)

    @Test fun passwordManagerInlineSuggestionsWired() {
        val svc = src("typewriter/TwKeyboardService.kt")
        assertTrue(svc.contains("onCreateInlineSuggestionsRequest") && svc.contains("onInlineSuggestionsResponse") && svc.contains("showInline("))
        assertTrue(res("xml/dk_typewriter_ime.xml").contains("supportsInlineSuggestions=\"true\""))
        val h = host(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        h.showInline(listOf(View(c), View(c)))
        assertEquals(View.VISIBLE, h.inlineStrip.visibility)
        h.showInline(emptyList())
        assertEquals(View.GONE, h.inlineStrip.visibility)
        // DK खुद कोई पासवर्ड नहीं रखता
        assertFalse(src("dkkb/DkPhotoHost.kt").contains("rememberPassword"))
    }

    // ---------------------------------------------------------------- Hinglish 3-4 सुझाव

    @Test fun hinglishGivesThreeDevanagariOptions() {
        DkWords.loadNow(c)
        for (r in listOf("kal", "kar", "pyar", "ghar")) {
            val s = DkWords.suggestions(DkWords.predict, DkWords.hinglish, r, r, autocorrect = true, english = false)
            assertTrue("$r -> $s", s.size >= 3)
            assertTrue("$r -> $s", s.none { it.startsWith("\"") })
            val bar = DkWords.bar(s, r, english = false, slots = DkWords.HI_SLOTS)
            assertEquals("$r -> $bar", "\"$r\"", bar[0])
            assertEquals("$r -> $bar", 1, bar.count { it == "\"$r\"" })
            assertTrue("$r -> $bar", bar.size >= 4)
        }
        assertTrue(TwTranslit.more("kar").isNotEmpty())
        // English पहले जैसा 3
        assertEquals(3, DkWords.bar(listOf("hello", "help", "hell"), "hel", english = true).size)
    }

    @Test fun hinglishBarShowsFourthSlot() {
        DkWords.loadNow(c)
        TwPrefs.setLang(c, TwLang.HINGLISH)
        val h = host()
        h.setLang(TwLang.HINGLISH)
        for (l in listOf("k", "a", "l")) h.onKey(DkKey(l, DkAction.CHAR), l)
        idle(); h.refreshTyped()
        assertTrue(h.kb.suggestions.toString(), h.kb.suggestions.size >= 4)
        assertEquals(View.VISIBLE, h.kb.sugMore.visibility)
        TwPrefs.setLang(c, TwLang.EN)
    }

    // ---------------------------------------------------------------- 📋 पैनल

    @Test fun clipTtlUnpinned24hPinned7Days() {
        var t = 1_000_000L
        val clip = TwClip(TwClip.HISTORY_MAX, TwClip.HISTORY_TTL_MS, TwClip.PIN_TTL_MS) { t }
        val a = clip.add("first note", false)!!
        clip.add("second note", false)
        clip.pin(a.id, true)
        t += 23 * 3_600_000L
        assertEquals(2, clip.items().size)
        t += 2 * 3_600_000L
        assertEquals("बिना पिन 24 घंटे बाद गया", listOf("first note"), clip.items().map { it.text })
        t += 6 * 24 * 3_600_000L
        assertTrue("पिन 7 दिन बाद गया", clip.items().isEmpty())
        // पुराना डिफ़ॉल्ट: पिन कभी नहीं हटता
        var u = 0L
        val old = TwClip { u }
        val p = old.add("keep me", false)!!
        old.pin(p.id, true); u += 365L * 24 * 3_600_000L
        assertEquals(1, old.items().size)
    }

    @Test fun clipSizesShrinkByRank() {
        assertEquals(18f, DkKbFit.clipSp(0, 1), 0f)
        assertEquals(10, DkKbFit.clipLines(0, 1))
        val sp = (0 until 8).map { DkKbFit.clipSp(it, 8) }
        assertEquals(sp.sortedDescending(), sp)
        assertTrue(sp.last() >= 12f)
        val lines = (0 until 5).map { DkKbFit.clipLines(it, 5) }
        assertEquals(listOf(5, 3, 2, 1, 1), lines)
        assertEquals(24, DkKbFit.hoursLeft(0L, false, 0L))
        assertEquals(168, DkKbFit.hoursLeft(0L, true, 0L))
    }

    @Test fun clipButtonOpensPanelPinsAndPastes() {
        val h = host()
        val kb = h.kb
        assertEquals("📋 सब-मिटाओ के बाएँ", kb.clearAll.left, kb.clipList.right)
        assertEquals(kb.settings.left, kb.clearAll.right)
        c.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("t", "Hello old copy"))
        h.clipboard.read(fresh = true); idle()
        c.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("t", "Newest copy here"))
        h.clipboard.read(fresh = true); idle()
        kb.clipList.performClick(); idle()
        assertEquals(View.VISIBLE, h.clipPanel.visibility)
        relayout(h)
        val texts = h.clipPanel.shown.map { it.text }
        assertEquals("नया पहले", "Newest copy here", texts.first())
        assertTrue(texts.contains("Hello old copy"))
        assertTrue(h.clipPanel.rows[0].textSize > h.clipPanel.rows[1].textSize)
        h.clipPanel.pins[1].performClick(); idle()
        assertTrue(h.clipPanel.shown.first { it.text == "Hello old copy" }.pinned)
        (h.clipPanel.rows[0].parent.parent as View).performClick(); idle()
        assertEquals(View.GONE, h.clipPanel.visibility)
        assertEquals("Newest copy here", edit.text.toString())
        // दोबारा 📋 = खुले, फिर 📋 = बंद
        kb.clipList.performClick(); idle(); kb.clipList.performClick(); idle()
        assertEquals(View.GONE, h.clipPanel.visibility)
    }

    @Test fun clipButtonSitsBesideClearWhileTyping() {
        val h = host()
        ic!!.commitText("hel", 1)
        h.refreshTyped(); idle(); relayout(h)
        val kb = h.kb
        assertEquals(kb.ghost.left, kb.clearAll.right)
        assertEquals(kb.clearAll.left, kb.clipList.right)
        assertTrue(kb.sugBar.right <= kb.clipList.left)
    }
}
