package com.dk.assistant.dkkb

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.widget.EditText
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import com.dk.assistant.typewriter.TwLang
import com.dk.assistant.typewriter.TwPrefs
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * 12 दिसंबर 2026 (मालिक: "KB2 में भाषा भी चेंज हो; इमोजी कुछ ही दिखते हैं - ऊपर कैटेगरी हों, टैप करो तो बाकी भी दिखें").
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class DkKb2LangEmojiDec12Test {
    private val c get() = ApplicationProvider.getApplicationContext<Application>()
    private val edit by lazy { EditText(c) }
    private var ic: InputConnection? = null
    private var info = EditorInfo()
    private var hidden = false

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun host(): DkPhotoHost {
        edit.inputType = android.text.InputType.TYPE_CLASS_TEXT
        info = EditorInfo()
        ic = edit.onCreateInputConnection(info)
        val h = DkPhotoHost(c, object : DkPhotoHost.Ime {
            override fun ic() = ic
            override fun info() = info
            override fun pickIme() = Unit
            override fun selectTheme(n: Int) = Unit
            override fun hide() { hidden = true }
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

    private fun shot(h: DkPhotoHost, name: String) {
        val b = Bitmap.createBitmap(h.width, h.height, Bitmap.Config.ARGB_8888)
        h.draw(Canvas(b))
        val dir = listOf(File("build"), File("app/build")).first { it.exists() }.let { File(it, "dkkb-shots") }.apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Before fun clean() { TwPrefs.p(c).edit().clear().commit() }

    private fun text() = edit.text.toString()

    @Test fun langPanelSwitchesToHindiKeys() {
        val h = host()
        assertEquals(TwLang.EN, h.kb.lang)
        h.kb.themeBox().performClick(); idle()
        assertEquals(View.VISIBLE, h.langPanel.visibility)
        assertEquals(TwLang.values().size, h.langPanel.buttons.size)
        h.layout(0, 0, h.measuredWidth, h.measuredHeight); h.langPanel.layout(0, h.kb.toolbarH, h.width, h.height)
        shot(h, "15_kb2_lang_panel")
        h.langPanel.buttons.getValue(TwLang.HI).performClick(); idle()
        assertEquals(View.GONE, h.langPanel.visibility)
        assertEquals(TwLang.HI, h.kb.lang)
        assertEquals(TwLang.HI, TwPrefs.lang(c))
        assertEquals("हिंदी ⌄", h.kb.langLabel.text.toString())
        assertTrue(h.kb.keys.any { it.key.label == "क" })
        assertFalse(h.kb.keys.any { it.key.label == "q" })
        tap(h, "क"); tap(h, "ा")
        assertEquals("का", text())
        // ⇧ = स्वर वाले बटन
        val sh = h.kb.keys.first { it.key.action == DkAction.SHIFT }
        sh.press(); sh.release(fire = true); idle()
        assertTrue(h.kb.keys.any { it.key.label == "अ" })
        // बटन एक-दूसरे पर नहीं चढ़ते (हर बटन अपने खाने में)
        for (k in h.kb.keys) assertTrue(k.bodyRect().width() <= k.cell.artW + 1f)
        shot(h, "13_kb2_hindi")
    }

    // 13 दिसंबर 2026 (मालिक: "नीचे का माइक और भाषा वाला बटन हटा देना"): नीचे का 🌐 हटा - भाषा अब ऊपर "English ⌄" वाले पन्ने से
    @Test fun langPanelSwitchesLanguagesAndMarathiGujaratiWork() {
        val h = host()
        h.onTheme(); idle()
        h.langPanel.buttons.getValue(TwLang.HI).performClick(); idle()
        assertEquals(TwLang.HI, h.kb.lang)
        h.onTheme(); idle()
        h.langPanel.buttons.getValue(TwLang.MR).performClick(); idle()
        assertEquals(TwLang.MR, h.kb.lang)
        assertTrue(h.kb.keys.any { it.key.label == "ळ" })
        h.setLang(TwLang.GU); idle()
        assertTrue(h.kb.keys.any { it.key.label == "ક" })
        h.setLang(TwLang.EN); idle()
        assertTrue(h.kb.keys.any { it.key.label == "q" })
    }

    @Test fun hinglishTurnsRomanIntoDevanagariOnSpace() {
        val h = host()
        h.setLang(TwLang.HINGLISH); idle()
        h.kb.shift = DKTypewriterKeyboardView.Shift.OFF
        for (ch in "namaste") tap(h, ch.toString())
        assertEquals("namaste", h.roman.toString())
        tap(h, " ")
        assertTrue(text(), text().startsWith(com.dk.assistant.typewriter.TwTranslit.word("namaste")))
        assertTrue(text().first().code in 0x0900..0x097F)
    }

    @Test fun emojiPanelHasCategoriesAndAllEmoji() {
        val h = host()
        tap(h, "emoji")
        assertEquals(View.VISIBLE, h.emojiPanel.visibility)
        assertEquals(DkEmoji.CATS.size + 1, h.emojiPanel.tabs.size)
        assertTrue(DkEmoji.ALL.size > 1500)
        assertEquals(1, h.emojiPanel.cat)
        assertTrue(h.emojiPanel.shown.size > 100)
        // खाना-पीना टैब
        val food = DkEmoji.CATS.indexOfFirst { it.icon == "🍕" } + 1
        h.emojiPanel.tabs[food].performClick(); idle()
        assertTrue("🍕" in h.emojiPanel.shown)
        // पैनल खुलने पर भी कीबोर्ड उतना ही ऊँचा (इमोजी की लंबी जाली अंदर खिसकती है)
        val dm = c.resources.displayMetrics
        repeat(2) {
            h.measure(View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(dm.heightPixels, View.MeasureSpec.AT_MOST))
            h.layout(0, 0, h.measuredWidth, h.measuredHeight)
        }
        idle()
        assertEquals(h.kb.measuredHeight, h.measuredHeight)
        assertEquals(h.kb.measuredHeight - h.kb.toolbarH, h.emojiPanel.height)
        shot(h, "14_kb2_emoji")
        h.emojiPanel.pick("🍕"); idle()
        assertEquals("🍕", text())
        // झंडे में भारत सबसे पहले
        h.emojiPanel.select(DkEmoji.CATS.size)
        assertEquals("🇮🇳", h.emojiPanel.shown.first())
        // हाल के
        h.emojiPanel.select(0)
        assertEquals(listOf("🍕"), h.emojiPanel.shown)
    }

    @Test fun emojiPanelDeleteSpaceAbc() {
        val h = host()
        tap(h, "emoji")
        h.emojiPanel.pick("😀"); h.emojiPanel.pick("🔥"); idle()
        assertEquals("😀🔥", text())
        val cb = h.emojiPanel
        // ⌫ पूरा इमोजी एक बार में
        val bottom = cb.getChildAt(cb.childCount - 1) as android.view.ViewGroup
        bottom.getChildAt(2).performClick(); idle()
        assertEquals("😀", text())
        bottom.getChildAt(1).performClick(); idle()
        assertEquals("😀 ", text())
        bottom.getChildAt(0).performClick(); idle()
        assertEquals(View.GONE, h.emojiPanel.visibility)
        assertEquals(DkPage.LETTERS, h.kb.page)
    }

    @Test fun emojiDataIsClean() {
        val all = DkEmoji.ALL
        assertEquals(all.size, all.toSet().size)
        assertTrue(all.none { it.isBlank() || it.any { ch -> ch.code in 0x1F3FB..0x1F3FF } })
        assertEquals(9, DkEmoji.CATS.size)
    }
}
