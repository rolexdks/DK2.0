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

    @Test fun typingHidesLeftAndBrandShowsTextAndRestoresWhenEmpty() {
        val h = host()
        for (l in listOf("h", "e", "y")) tap(h, l)
        val kb = h.kb
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(500))
        assertTrue(kb.typingShown)
        assertEquals("hey", kb.typed.text.toString().lowercase())
        assertEquals(View.VISIBLE, kb.typed.visibility)
        // ⚙ / सब-मिटाओ / 👻 टाइपिंग में भी
        for (v in listOf(kb.clearAll, kb.settings, kb.ghost)) { assertEquals(View.VISIBLE, v.visibility); assertEquals(1f, v.alpha, 0f) }
        shot(h, "11_kb2_toolbar_typing")
        // सब-मिटाओ = खाना खाली, DKAI तुरंत वापस
        kb.clearAll.performClick(); idle()
        assertEquals("", edit.text.toString())
        assertFalse(kb.typingShown)
        assertEquals(1f, kb.brand.alpha, 0f)
        assertEquals(View.VISIBLE, kb.brand.visibility)
        assertEquals(View.INVISIBLE, kb.typed.visibility)
    }

    @Test fun ghostTapStartsVoiceNotSettingsOrApp() {
        val h = host()
        val app = shadowOf(c)
        while (app.nextStartedActivity != null) Unit
        h.kb.ghost.performClick(); idle()
        val started = app.nextStartedActivity
        // Robolectric में माइक की इजाज़त नहीं -> इजाज़त माँगने वाला पन्ना, न सेटिंग न ऐप
        assertEquals(com.dk.assistant.typewriter.TwPermActivity::class.java.name, started?.component?.className)
        assertFalse(hidden)
        // इजाज़त हो तो भूत सुनता है; बोला हुआ अक्षर-अक्षर खाने में
        shadowOf(c).grantPermissions(android.Manifest.permission.RECORD_AUDIO)
        h.final("hello dk")
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(2))
        assertEquals("hello dk", edit.text.toString().lowercase())
        assertEquals("hello dk", h.kb.typed.text.toString().lowercase())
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
        // चित्र Canvas से नहीं बनते
        assertFalse(view.contains("drawCircle") || view.contains("drawRoundRect") || view.contains("LinearGradient"))
    }
}
