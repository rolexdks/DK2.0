package com.dk.assistant.dkkb

import android.app.Application
import android.os.Looper
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.widget.EditText
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

/**
 * 12 दिसंबर 2026 (मालिक: "लिखते ही DK AI keeps stopping, लैग"): DK कीबोर्ड 2 (फ़ोटो वाला) पर असली तरह दबाना-छोड़ना.
 * पहले हर बटन छोड़ते ही SpringForce बिना final position -> crash. अब: लिखना, मिटाना, Enter, Shift, पन्ने - बिना crash.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class DkPhotoHostTest {
    private val c get() = ApplicationProvider.getApplicationContext<Application>()
    private val edit by lazy { EditText(c) }
    private var ic: InputConnection? = null
    private var info = EditorInfo()
    private var theme = 0

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun host(): DkPhotoHost {
        edit.inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        edit.imeOptions = EditorInfo.IME_ACTION_SEND
        info = EditorInfo()
        ic = edit.onCreateInputConnection(info)
        val h = DkPhotoHost(c, object : DkPhotoHost.Ime {
            override fun ic() = ic
            override fun info() = info
            override fun pickIme() = Unit
            override fun selectTheme(n: Int) { theme = n }
        })
        // असली window जैसा: Activity में लगाओ ताकि spring animation सच में चले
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
        val k = h.kb.keyView(label) ?: h.kb.keys.first { it.key.label == label }
        // छोटा टैप (उँगली 400ms से कम) - बीच में घड़ी आगे नहीं
        k.press(); k.release(fire = !k.key.repeats); idle()
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(600))
    }

    private fun tapAction(h: DkPhotoHost, a: DkAction) {
        val k = h.kb.keys.first { it.key.action == a }
        k.press(); k.release(fire = !k.key.repeats); idle()
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(600))
    }

    @Test fun typingPressReleaseNeverCrashes() {
        val h = host()
        val enter = h.kb.keys.first { it.key.action == DkAction.ENTER }
        assertEquals("Enter = Send", c.getString(com.dk.assistant.R.string.dkkb_act_send), enter.label)
        for (l in listOf("h", "e", "l", "l", "o")) tap(h, l)
        tapAction(h, DkAction.SPACE)
        tap(h, "d"); tap(h, "k")
        tapAction(h, DkAction.DELETE)
        assertEquals("Hello d", edit.text.toString())
        // बटन छोड़ने के बाद अपनी जगह पर (spring पूरी)
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(2))
        for (k in h.kb.keys) { assertEquals("${k.key.label} नीचे", 0f, k.translationY, 0.5f); assertEquals("${k.key.label} आकार", 1f, k.scaleX, 0.02f) }
        // ⌫ दबाए रखना = लगातार मिटाना, छोड़ते ही रुकना
        val del = h.kb.keys.first { it.key.action == DkAction.DELETE }
        del.press(); shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(700)); del.release(fire = false); idle()
        val afterHold = edit.text.toString()
        assertTrue("दबाए रखने पर कई अक्षर मिटे: '$afterHold'", afterHold.length <= "Hello d".length - 2)
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(1))
        assertEquals("छोड़ते ही रुका", afterHold, edit.text.toString())
        edit.setText("Hello ")
        edit.setSelection(edit.text.length)
        tap(h, "d")
        // पन्ने बदलना + वापस
        tapAction(h, DkAction.PAGE_NUM); tap(h, "1"); tapAction(h, DkAction.PAGE_ABC)
        assertEquals("Hello d1", edit.text.toString().lowercase().replaceFirstChar { it.uppercase() })
    }

    @Test fun shiftAndNoThemeBar() {
        val h = host()
        tap(h, "a") // वाक्य की शुरुआत = अपने-आप बड़ा
        tapAction(h, DkAction.SHIFT)
        tap(h, "b")
        tap(h, "c")
        assertEquals("ABc", edit.text.toString())
        // 12 दिसंबर 2026 (मालिक: "DK कीबोर्ड 1 हटाओ, थीम बदलने का विकल्प हटे"): "English ⌄" से थीम पट्टी नहीं खुलती
        h.onTheme()
        assertEquals("थीम कभी नहीं चुनी गई", 0, theme)
        val src = listOf(File("src/main/java/com/dk/assistant/dkkb"), File("app/src/main/java/com/dk/assistant/dkkb")).first { it.isDirectory }
        assertTrue(!File(src, "DkPhotoHost.kt").readText().contains("themeBar"))
    }

    @Test fun releaseWhenDetachedDoesNotCrash() {
        val h = host()
        val k = h.kb.keyView("q")!!
        k.press()
        (h.parent as android.view.ViewGroup).removeView(h)
        k.release(fire = true)
        idle()
        assertEquals(0f, k.translationY, 0.01f)
    }

    @Test fun everySpringHasFinalPosition() {
        // जड़ से: कोई SpringForce() बिना मंज़िल के नहीं (वही crash दोबारा न आए)
        val src = listOf(File("src/main/java/com/dk/assistant/dkkb"), File("app/src/main/java/com/dk/assistant/dkkb")).first { it.isDirectory }
        val all = src.walkTopDown().filter { it.extension == "kt" }.joinToString("\n") { it.readText() }
        assertTrue("SpringForce() खाली नहीं", !Regex("SpringForce\\(\\s*\\)").containsMatchIn(all))
    }
}
