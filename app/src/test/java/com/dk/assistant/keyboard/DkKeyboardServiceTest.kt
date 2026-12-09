package com.dk.assistant.keyboard

import android.app.Activity
import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.text.InputType
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.widget.EditText
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * 9 दिसंबर 2026: असली DkKeyboardService + असली Android EditText (Robolectric) - बटन दबाओ, खाने में क्या लिखा गया जाँचो.
 * साथ में कीबोर्ड की असली रेंडर की हुई तस्वीरें build/kb-shots/ में (PR के लिए).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class DkKeyboardServiceTest {
    private lateinit var act: Activity
    private lateinit var et: EditText
    private lateinit var svc: DkKeyboardService
    private lateinit var view: View

    @Before fun setUp() {
        act = Robolectric.buildActivity(Activity::class.java).setup().get()
        act.getSharedPreferences("dk_kb", 0).edit().clear().commit()
        KbStore.dictFile(act).delete()
        svc = Robolectric.buildService(DkKeyboardService::class.java).create().get()
        view = svc.onCreateInputView()
        waitDict()
    }

    @After fun tearDown() { act.getSharedPreferences("dk_kb", 0).edit().clear().commit() }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun waitDict() {
        repeat(100) {
            idle()
            if (svc.predict.known("hello")) return
            Thread.sleep(20)
        }
    }

    private fun start(inputType: Int, imeOptions: Int = 0): InputConnection {
        et = EditText(act).apply { this.inputType = inputType; this.imeOptions = imeOptions }
        act.setContentView(et)
        et.requestFocus()
        val ei = EditorInfo()
        val ic = requireNotNull(et.onCreateInputConnection(ei))
        val m = android.inputmethodservice.InputMethodService::class.java.getDeclaredMethod(
            "doStartInput", InputConnection::class.java, EditorInfo::class.java, Boolean::class.javaPrimitiveType)
        m.isAccessible = true
        m.invoke(svc, ic, ei, false)
        svc.onStartInputView(ei, false)
        idle()
        return ic
    }

    private fun tap(s: String) {
        for (ch in s) {
            when (ch) {
                ' ' -> svc.onKey(Key(" ", Codes.SPACE))
                '\b' -> svc.onKey(Key("⌫", Codes.DELETE))
                '\n' -> svc.onKey(Key("⏎", Codes.ENTER))
                else -> svc.onKey(Key(ch.toString().lowercase()).let { if (ch.isUpperCase() && !svc.shifted) { svc.onKey(Key("⇧", Codes.SHIFT)); it } else it })
            }
            idle()
        }
    }

    private val text get() = et.text.toString()
    private val sentence = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES

    @Test fun typesIntoRealEditTextWithAutoCapAndAutocorrect() {
        start(sentence)
        assertTrue("वाक्य की शुरुआत = Shift", svc.shifted)
        tap("hello teh ")
        assertEquals("Hello the ", text)
        // ऑटो-करेक्ट के तुरंत बाद ⌫ = जो लिखा था वही
        tap("\b")
        assertEquals("Hello teh", text)
        tap("\b\b\b")
        assertEquals("Hello ", text)
    }

    @Test fun doubleSpacePeriodAndNextSentenceCaps() {
        start(sentence)
        tap("ok  ")
        assertEquals("Ok. ", text)
        assertTrue(svc.shifted)
    }

    @Test fun hinglishConvertsOnSpace() {
        start(sentence)
        svc.switchLang(KbLang.HINGLISH)
        tap("namaste aap kaise hain")
        svc.onText("?")
        idle()
        assertEquals("नमस्ते आप कैसे हैं?", text)
    }

    @Test fun hinglishSuggestionKeepsRomanIfWanted() {
        start(sentence)
        svc.switchLang(KbLang.HINGLISH)
        tap("ok")
        val s = requireNotNull(svc.strip).suggestions
        assertTrue(s.last() == "\"ok\"")
        svc.onSuggestion(s.size - 1, s.last())
        idle()
        assertEquals("ok ", text)
    }

    @Test fun hindiKeysAndDelete() {
        start(sentence)
        svc.switchLang(KbLang.HI)
        listOf("न", "म", "स", "्", "त", "े").forEach { svc.onKey(Key(it)); idle() }
        assertEquals("नमस्ते", text)
        svc.onKey(Key("⌫", Codes.DELETE)); idle()
        assertEquals("नमस्त", text)
    }

    @Test fun suggestionTapReplacesWord() {
        start(sentence)
        tap("keyb")
        val s = requireNotNull(svc.strip).suggestions
        assertTrue(s.toString(), s.any { it.equals("keyboard", true) })
        val i = s.indexOfFirst { it.equals("keyboard", true) }
        svc.onSuggestion(i, s[i])
        idle()
        assertEquals("Keyboard ", text)
    }

    @Test fun passwordFieldNoSuggestionsNoLearning() {
        start(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        assertTrue(svc.field.password)
        tap("zqxwvy ")
        assertFalse(svc.predict.known("zqxwvy"))
        assertTrue(requireNotNull(svc.strip).suggestions.isEmpty())
        assertTrue(KbTool.MIC in requireNotNull(svc.strip).hidden)
    }

    @Test fun normalFieldLearnsLocally() {
        start(sentence)
        tap("rolexdks ")
        assertTrue(svc.predict.known("rolexdks"))
    }

    @Test fun incognitoDoesNotLearn() {
        start(sentence, EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)
        tap("qwzrtpl ")
        assertFalse(svc.predict.known("qwzrtpl"))
    }

    @Test fun numberFieldOpensPhonePad() {
        start(InputType.TYPE_CLASS_PHONE)
        assertEquals(Page.PHONE, svc.page)
        tap("98")
        assertEquals("98", text)
    }

    @Test fun multiLineEnterAddsNewLine() {
        start(sentence or InputType.TYPE_TEXT_FLAG_MULTI_LINE)
        tap("hi\nok")
        assertEquals("Hi\nOk", text)
    }

    @Test fun symbolsPageAndEmoji() {
        start(InputType.TYPE_CLASS_TEXT)
        svc.onKey(Key("?123", Codes.SYMBOLS)); idle()
        assertEquals(Page.SYMBOLS, svc.page)
        svc.onKey(Key("@")); svc.onText("😀"); idle()
        assertEquals("@😀", text)
        svc.onKey(Key("⌫", Codes.DELETE)); idle()
        assertEquals("@", text)
    }

    @Test fun cursorMoveBySpaceDrag() {
        start(InputType.TYPE_CLASS_TEXT)
        tap("abc")
        svc.onCursor(-2); idle()
        svc.onText("X"); idle()
        assertEquals("aXbc", text)
    }

    @Test fun capsLockOnDoubleShift() {
        start(InputType.TYPE_CLASS_TEXT)
        svc.onKey(Key("⇧", Codes.SHIFT)); svc.onKey(Key("⇧", Codes.SHIFT)); idle()
        assertTrue(svc.capsLock)
        tap("ab")
        assertEquals("AB", text)
    }

    @Test fun panelsOpenAndClose() {
        start(sentence)
        for (t in listOf(KbTool.EMOJI, KbTool.CLIP, KbTool.LANG, KbTool.THEME, KbTool.TRANSLATE)) {
            svc.openPanel(t); idle()
            assertEquals(t, svc.panelTool)
            svc.closePanel(); idle()
            assertEquals(null, svc.panelTool)
        }
    }

    // ---------------- असली रेंडर की हुई तस्वीरें
    private fun shot(name: String) {
        val w = act.resources.displayMetrics.widthPixels
        view.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        view.layout(0, 0, view.measuredWidth, view.measuredHeight)
        val b = Bitmap.createBitmap(view.measuredWidth, view.measuredHeight, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(b))
        assertTrue(view.measuredHeight > 200)
        // खाली / एक रंग नहीं
        val px = IntArray(b.width * b.height); b.getPixels(px, 0, b.width, 0, 0, b.width, b.height)
        assertTrue(px.toSet().size > 50)
        val dir = File("build/kb-shots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun renderScreenshots() {
        start(sentence)
        shot("01_english_dk")
        tap("hel")
        shot("02_suggestions")
        tap("\b\b\b")
        svc.switchLang(KbLang.HI); idle()
        shot("03_hindi")
        svc.onKey(Key("⇧", Codes.SHIFT)); idle()
        shot("04_hindi_shift")
        svc.switchLang(KbLang.HINGLISH); idle()
        tap("namaste aap kais")
        shot("05_hinglish")
        svc.switchLang(KbLang.EN); idle()
        svc.onKey(Key("?123", Codes.SYMBOLS)); idle()
        shot("06_symbols")
        svc.onKey(Key("ABC", Codes.LETTERS)); idle()
        svc.openPanel(KbTool.EMOJI); idle()
        shot("07_emoji")
        assertEquals("पैनल बटनों से लंबा नहीं", svc.keys?.measuredHeight, svc.panel?.measuredHeight)
        svc.openPanel(KbTool.CLIP); idle()
        shot("08_clipboard")
        svc.openPanel(KbTool.TRANSLATE); idle()
        shot("09_translate")
        svc.openPanel(KbTool.THEME); idle()
        shot("10_theme_panel")
        svc.closePanel()
        for (p in listOf(KbTheme.LIGHT, KbTheme.AMOLED, KbTheme.FUTURE)) {
            KbStore.setTheme(act, KbTheme.preset(p)); svc.applyPrefs(); idle()
            shot("11_theme_$p")
        }
        KbStore.setTheme(act, KbTheme())
        svc.applyPrefs()
        start(InputType.TYPE_CLASS_PHONE)
        shot("12_phone")
        start(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        shot("13_password")
    }
}
