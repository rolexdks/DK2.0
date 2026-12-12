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
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * 12 दिसंबर 2026 (मालिक: "KB2 में भी ऊपर English, DKAI + लहर, ⚙, सब-मिटाओ, 👻; 👻 दबाने पर सेटिंग / ऐप नहीं -
 * आवाज़ से टाइपिंग; लिखते ही अक्षर ऊपर पट्टी में, खाली होते ही वापस").
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class DkKb2ToolbarDec12Test {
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

    @Test fun toolbarHasBrandSettingsClearGhostAndNoDkAppButton() {
        val h = host()
        val kb = h.kb
        val tb = kb.toolbarH
        for (v in listOf(kb.brand, kb.clearAll, kb.settings, kb.ghost)) {
            assertEquals(View.VISIBLE, v.visibility)
            assertTrue(v.bottom <= tb && v.width > 0)
        }
        // दाएँ से: 👻 | ⚙ | सब-मिटाओ, भूत सबसे दाएँ (12dp किनारा)
        assertTrue(kb.ghost.right <= kb.width)
        assertEquals(kb.ghost.left, kb.settings.right)
        assertEquals(kb.settings.left, kb.clearAll.right)
        // बीच "DKAI" बाएँ "English" और दाएँ बटनों के बीच, किसी से टकराता नहीं
        assertTrue(kb.brand.right <= kb.clearAll.left)
        val brandText = (kb.brand.getChildAt(0) as android.widget.TextView).text.toString()
        assertEquals("DKAI", brandText)
        shot(h, "10_kb2_toolbar_idle")
    }

    /**
     * 12 दिसंबर 2026 (बाद में, मालिक): टाइपिंग में English, DKAI, ⚙ छिपें; खाली = सब वापस.
     * 12 दिसंबर 2026 (तीसरा बदलाव, मालिक: "लिखा हुआ नहीं, सही शब्द का सुझाव; सब-मिटाओ और 👻 रहें"): पट्टी पर सुझाव, सब-मिटाओ दिखता.
     */
    @Test fun typingShowsSuggestionsKeepsClearAndGhostAndRestoresWhenEmpty() {
        DkWords.loadNow(c)
        val h = host()
        for (l in listOf("h", "e", "l")) tap(h, l)
        val kb = h.kb
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(500))
        assertTrue(kb.typingShown)
        assertEquals("लिखा हुआ नहीं दिखता", View.INVISIBLE, kb.typed.visibility)
        assertEquals(View.VISIBLE, kb.sugBar.visibility)
        assertTrue("सुझाव आए", kb.suggestions.isNotEmpty())
        assertFalse("लिखा शब्द ही सुझाव नहीं", kb.suggestions.any { it.equals("hel", ignoreCase = true) })
        assertTrue("आगे पूरा होने वाला शब्द", kb.suggestions.any { it.lowercase().startsWith("hel") && it.length > 3 })
        for (v in listOf(kb.brand, kb.settings)) { assertEquals(View.INVISIBLE, v.visibility); assertFalse(v.isEnabled) }
        for (v in listOf(kb.clearAll, kb.ghost)) { assertEquals(View.VISIBLE, v.visibility); assertEquals(1f, v.alpha, 0f); assertTrue(v.isEnabled) }
        assertTrue("सुझाव सब-मिटाओ तक", kb.sugBar.right <= kb.clearAll.left)
        shot(h, "11_kb2_toolbar_typing")
        // खाना खाली = सब तुरंत वापस
        edit.setText(""); h.refreshTyped()
        assertFalse(kb.typingShown)
        for (v in listOf(kb.brand, kb.clearAll, kb.settings)) { assertEquals(View.VISIBLE, v.visibility); assertEquals(1f, v.alpha, 0f); assertTrue(v.isEnabled) }
        assertEquals(View.INVISIBLE, kb.typed.visibility)
        assertEquals(View.INVISIBLE, kb.sugBar.visibility)
        // सब-मिटाओ (खाली नहीं हो तब)
        edit.setText("abc"); edit.setSelection(0)
        kb.clearAll.performClick(); idle()
        assertEquals("", edit.text.toString())
    }

    @Test fun ghostListeningAnimatesWithoutHintText() {
        val h = host()
        h.kb.ghostOn = true
        assertTrue("👻 सुनते समय हिलता-डुलता", h.kb.ghostAnimating)
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(400))
        assertTrue("अब भी (लगातार)", h.kb.ghostAnimating)
        assertTrue("सच में हिला", h.kb.ghost.translationY != 0f || h.kb.ghost.rotation != 0f)
        h.refreshTyped()
        assertFalse("कोई 'फिर दबाएँ' संदेश नहीं", h.kb.typed.text.toString().contains("दबाएँ"))
        assertFalse(h.kb.typingShown)
        h.kb.ghostOn = false
        assertFalse(h.kb.ghostAnimating)
        assertEquals(0f, h.kb.ghost.translationY, 0f); assertEquals(0f, h.kb.ghost.rotation, 0f)
    }

    @Test fun ghostTypingPressesRealKeys() {
        val h = host()
        h.final("hi")
        // पहला अक्षर तुरंत - उसका बटन सच में दबा
        val k = h.kb.keyView("h")!!
        assertTrue("h का बटन दबा", k.down)
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(2))
        assertEquals("hi", edit.text.toString().lowercase())
        assertFalse("छूटा", k.down)
        assertEquals(0f, k.translationY, 0.5f)
    }

    /** ⚙ लंबा दबाओ = कीबोर्ड के अंदर की सेटिंग; अक्षर का साइज़ / ऊँचाई / आवाज़ तुरंत लगें और सहेजे जाएँ */
    @Test fun settingsLongPressOpensPanelAndChangesApply() {
        val P = com.dk.assistant.dk2kb.Dk2Prefs
        P.p(c).edit().clear().commit()
        val h = host()
        assertEquals(View.GONE, h.panel.visibility)
        assertTrue(h.kb.settings.performLongClick()); idle()
        assertEquals(View.VISIBLE, h.panel.visibility)
        val dm = c.resources.displayMetrics
        fun relayout() = repeat(2) {
            h.measure(View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(dm.heightPixels, View.MeasureSpec.AT_MOST))
            h.layout(0, 0, h.measuredWidth, h.measuredHeight)
        }
        relayout()
        shot(h, "12_kb2_settings_panel")
        fun row(i: Int) = (h.panel.getChildAt(0) as android.view.ViewGroup).getChildAt(i) as android.view.ViewGroup
        // पंक्ति 1 = अक्षर का साइज़: [नाम][−][%][+]
        row(1).getChildAt(3).performClick(); row(1).getChildAt(3).performClick()
        assertEquals(120, P.letter(c))
        assertEquals("120%", h.panel.letterValue.text.toString())
        assertEquals(1.2f, h.kb.keyView("q")!!.textScale, 0.001f)
        row(1).getChildAt(1).performClick()
        assertEquals(110, P.letter(c))
        // 12 दिसंबर 2026 (मालिक): अक्षर का साइज़ 200% तक
        repeat(15) { row(1).getChildAt(3).performClick() }
        assertEquals(200, P.letter(c))
        assertEquals("200%", h.panel.letterValue.text.toString())
        assertEquals(2f, h.kb.keyView("q")!!.textScale, 0.001f)
        repeat(9) { row(1).getChildAt(1).performClick() }
        assertEquals(110, P.letter(c))
        // ऊँचाई
        val before = h.kb.chassisH
        row(2).getChildAt(3).performClick()
        assertEquals(105, h.kb.heightPct)
        relayout()
        assertTrue("ऊँचा हुआ", h.kb.chassisH > before)
        // आवाज़ / कंपन बंद
        h.panel.soundToggle.performClick(); h.panel.vibrateToggle.performClick()
        assertFalse(P.sound(c)); assertFalse(P.vibrate(c))
        assertFalse(h.kb.keyView("q")!!.isHapticFeedbackEnabled)
        // भूत की रफ़्तार
        h.panel.speeds[2].performClick()
        assertEquals(P.GHOST_SPEEDS[2], P.ghostSpeed(c))
        // पहले जैसा
        row(6).getChildAt(0).performClick()
        assertEquals(100, P.letter(c)); assertTrue(P.sound(c))
        // ✕ = बंद
        row(0).getChildAt(1).performClick()
        assertEquals(View.GONE, h.panel.visibility)
        P.p(c).edit().clear().commit()
    }

    @Test fun settingsOpensKeyboardSettings() {
        val h = host()
        h.kb.settings.performClick(); idle()
        val i = shadowOf(c).nextStartedActivity
        assertEquals(com.dk.assistant.SettingsActivity::class.java.name, i?.component?.className)
        assertTrue(hidden)
    }

    @Test fun sourceWiring() {
        val dir = listOf(File("src/main/java/com/dk/assistant/dkkb"), File("app/src/main/java/com/dk/assistant/dkkb")).first { it.isDirectory }
        val view = File(dir, "DKTypewriterKeyboardView.kt").readText()
        assertFalse("दाएँ वाला DK ऐप बटन हटा", view.contains("R.drawable.ic_dk_ai"))
        assertTrue(view.contains("R.drawable.ic_kb1_ghost") && view.contains("R.drawable.ic_kb1_settings") &&
            view.contains("R.drawable.ic_kb1_clear_all") && view.contains("R.drawable.ic_squiggle_line"))
        assertTrue(view.contains("listener.onGhost()"))
        val host = File(dir, "DkPhotoHost.kt").readText()
        assertTrue(host.contains("TwGhostVoice(context, this)"))
        assertFalse("सुनते समय 'फिर दबाएँ' लिखा नहीं", host.contains("dkkb_ghost_listen"))
        // चित्र Canvas से नहीं बनते
        assertFalse(view.contains("drawCircle") || view.contains("drawRoundRect") || view.contains("LinearGradient"))
    }
}
