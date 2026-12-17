package com.dk.assistant.dkkb

import android.app.Application
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.widget.EditText
import androidx.test.core.app.ApplicationProvider
import com.dk.assistant.dk2kb.Dk2Prefs
import com.dk.assistant.typewriter.TwLang
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * 17 दिसंबर 2026 (मालिक: "QWERTYUIOP प्रेस एंड होल्ड करके रखता है तो नंबर आता है 1, 2, 3... जितना भी कीबोर्ड के फीचर होते
 * हैं इसमें डालो"; "साउंड चुभ रहा है... तुरंत बजना चाहिए"; "वाइब्रेशन बढ़ाने का ऑप्शन"):
 * लंबा दबाना (अंक / चिह्न / é), कोने का संकेत, Space दो बार = ". ", Space खिसकाओ = cursor, ⌫ खिसकाओ = शब्द,
 * कंपन की ताक़त, आवाज़ की ताक़त, पहले आवाज़ फिर animation, कम तीखी आवाज़ें.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class DkKb2LongPressHapticsDec17Test {
    private val c get() = ApplicationProvider.getApplicationContext<Application>()
    private val edit by lazy { EditText(c) }
    private var ic: InputConnection? = null
    private var info = EditorInfo()

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()
    private fun idleFor(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(ms))

    @Before fun clean() { Dk2Prefs.p(c).edit().clear().commit() }
    @After fun settle() { idleFor(2000) }

    private fun host(): DkPhotoHost {
        edit.inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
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

    private fun key(h: DkPhotoHost, label: String) = h.kb.keys.first { it.key.label == label }

    private fun touch(k: View, action: Int, dx: Float = 0f) {
        val t = SystemClock.uptimeMillis()
        val e = MotionEvent.obtain(t, t, action, k.width / 2f + dx, k.height / 2f, 0)
        e.setLocation(k.width / 2f + dx, k.height / 2f)
        k.dispatchTouchEvent(e); e.recycle()
    }

    private fun tap(h: DkPhotoHost, label: String) {
        val k = key(h, label)
        touch(k, MotionEvent.ACTION_DOWN); touch(k, MotionEvent.ACTION_UP); idle()
    }

    private fun text() = edit.text.toString()

    @Test fun topRowLongPressGivesDigitsAndOtherRowsSymbols() {
        val L = DkKbLayout
        val row = "qwertyuiop"
        for ((i, ch) in row.withIndex()) assertEquals("$ch", ((i + 1) % 10).toString(), L.longPress(DkKey(ch.toString()), DkPage.LETTERS, TwLang.EN, 0, i).first())
        assertEquals("@", L.longPress(DkKey("a"), DkPage.LETTERS, TwLang.EN, 1, 0).first())
        assertEquals("?", L.longPress(DkKey("m"), DkPage.LETTERS, TwLang.EN, 2, 7).first())
        assertTrue("é", "é" in L.longPress(DkKey("e"), DkPage.LETTERS, TwLang.EN, 0, 2))
        assertTrue("⇧ = É", "É" in L.longPress(DkKey("e"), DkPage.LETTERS, TwLang.EN, 0, 2, shifted = true))
        assertEquals(",", L.longPress(DkKey("."), DkPage.LETTERS, TwLang.EN, 3, 3).first())
        assertEquals("½ जैसे भिन्न", "¹", L.longPress(DkKey("1"), DkPage.NUM, TwLang.EN, 0, 0).first())
        // हिंदी की ऊपर की पंक्ति: 1-0 और देवनागरी अंक
        assertEquals(listOf("1", "१"), L.longPress(DkKey("ा"), DkPage.LETTERS, TwLang.HI, 0, 0))
        assertEquals(listOf("0", "०"), L.longPress(DkKey("ं"), DkPage.LETTERS, TwLang.HI, 0, 9))
        assertTrue("Shift / ⌫ पर कुछ नहीं", L.longPress(DkKey("del", DkAction.DELETE), DkPage.LETTERS, TwLang.EN, 2, 8).isEmpty())
    }

    @Test fun hintsOnKeysAndTurnOff() {
        val h = host()
        assertEquals("1", key(h, "q").hint)
        assertEquals("0", key(h, "p").hint)
        assertEquals("@", key(h, "a").hint)
        assertNull(key(h, "shift").hint)
        Dk2Prefs.setBool(c, Dk2Prefs.LONG_PRESS, false); h.applyPrefs(); idle()
        assertNull("बंद = कोई संकेत नहीं", key(h, "q").hint)
    }

    @Test fun holdQTypesOneNotQ() {
        val h = host()
        val q = key(h, "q")
        touch(q, MotionEvent.ACTION_DOWN)
        idleFor(TypewriterKeyView.LONG_MS + 50)
        assertEquals(listOf("1"), h.kb.popup)
        assertTrue("पट्टी बटन के ऊपर", h.kb.popupRect.bottom <= q.top + q.height / 2f)
        touch(q, MotionEvent.ACTION_UP); idle()
        assertEquals("1", text())
        assertTrue(h.kb.popup.isEmpty())
        // छोटा टैप = साधारण q
        tap(h, "q")
        assertEquals("1q", text())
    }

    @Test fun holdEAndSlideToAccent() {
        val h = host()
        val e = key(h, "e")
        touch(e, MotionEvent.ACTION_DOWN)
        idleFor(TypewriterKeyView.LONG_MS + 50)
        assertTrue(h.kb.popup.size >= 2)
        h.kb.selectPopupForShot(1)
        touch(e, MotionEvent.ACTION_UP); idle()
        assertEquals("é", text())
    }

    @Test fun doubleSpaceGivesPeriod() {
        val h = host()
        tap(h, "h"); tap(h, "i"); tap(h, " "); tap(h, " ")
        assertEquals("hi. ", text().lowercase())
        // बीच में अक्षर = दो अलग Space, कोई विराम नहीं
        tap(h, "a"); tap(h, " "); tap(h, "b"); tap(h, " ")
        assertFalse(text().endsWith("b. "))
        Dk2Prefs.setBool(c, Dk2Prefs.DOUBLE_SPACE, false); h.applyPrefs()
        tap(h, "x"); tap(h, " "); tap(h, " ")
        assertTrue(text().endsWith("x  "))
    }

    @Test fun slideOnSpaceMovesCursor() {
        val h = host()
        for (ch in "abcd") tap(h, ch.toString())
        assertEquals(4, edit.selectionStart)
        val sp = key(h, " ")
        val step = TypewriterKeyView.CURSOR_STEP_DP * c.resources.displayMetrics.density
        touch(sp, MotionEvent.ACTION_DOWN)
        touch(sp, MotionEvent.ACTION_MOVE, -step * 3.2f)
        touch(sp, MotionEvent.ACTION_UP); idle()
        assertEquals("खिसकाना = कोई Space नहीं", "abcd", text().lowercase())
        assertEquals("cursor 3 खाने बाएँ", 1, edit.selectionStart)
    }

    @Test fun slideLeftFromDeleteRemovesWholeWords() {
        val h = host()
        ic!!.commitText("hello big world", 1)
        val del = key(h, "del")
        val step = TypewriterKeyView.WORD_STEP_DP * c.resources.displayMetrics.density
        touch(del, MotionEvent.ACTION_DOWN)
        // दबाते ही एक अक्षर (पहले जैसा)
        assertEquals("hello big worl", text())
        touch(del, MotionEvent.ACTION_MOVE, -(TypewriterKeyView.SLIDE_START_DP * c.resources.displayMetrics.density + step * 1.2f))
        touch(del, MotionEvent.ACTION_UP); idle()
        assertEquals("दो शब्द एक साथ", "hello ", text())
    }

    @Test fun vibrationStrengthStepsInPanelAndScalesTheTap() {
        val h = host()
        assertEquals(Dk2Prefs.VIBE_DEFAULT, h.haptics.strength)
        // + बटन 10 बार: 100 पर रुकता है
        val plus = (h.panel.vibeValue.parent as android.view.ViewGroup).let { it.getChildAt(it.indexOfChild(h.panel.vibeValue) + 1) }
        val minus = (h.panel.vibeValue.parent as android.view.ViewGroup).let { it.getChildAt(it.indexOfChild(h.panel.vibeValue) - 1) }
        repeat(10) { plus.performClick() }
        assertEquals(Dk2Prefs.VIBE_MAX, Dk2Prefs.vibe(c))
        assertEquals(Dk2Prefs.VIBE_MAX, h.haptics.strength)
        assertEquals("100%", h.panel.vibeValue.text.toString())
        tap(h, "g")
        val strong = h.haptics.lastAmp
        repeat(20) { minus.performClick() }
        assertEquals(Dk2Prefs.VIBE_MIN, h.haptics.strength)
        tap(h, "g")
        assertTrue("ताक़त घटी = झटका हल्का (${h.haptics.lastAmp} < $strong)", h.haptics.lastAmp < strong)
        assertTrue(DkHaptics.amplitudeFor(0.1f) >= 50 && DkHaptics.amplitudeFor(1f) == 255)
        assertTrue(DkHaptics.durationFor(1f, true) in 12L..22L)
        assertTrue(DkHaptics.durationFor(1f, false) > DkHaptics.durationFor(0.1f, false))
        // कंपन बंद = कोई झटका नहीं
        h.panel.vibrateToggle.performClick()
        assertFalse(h.haptics.enabled)
    }

    @Test fun volumeStepsInPanel() {
        val h = host()
        val plus = (h.panel.volumeValue.parent as android.view.ViewGroup).let { it.getChildAt(it.indexOfChild(h.panel.volumeValue) + 1) }
        repeat(5) { plus.performClick() }
        assertEquals(Dk2Prefs.VOLUME_MAX, Dk2Prefs.volume(c))
        assertEquals("100%", h.panel.volumeValue.text.toString())
    }

    @Test fun soundFiresBeforeAnimationAndHapticsOffMainThread() {
        val src = listOf(File("src/main/java"), File("app/src/main/java")).first { it.isDirectory }
        val kv = File(src, "com/dk/assistant/dkkb/TypewriterKeyView.kt").readText()
        val press = kv.substring(kv.indexOf("fun press()"))
        assertTrue("आवाज़ animation से पहले", press.indexOf("listener.onKeyDown(this)") in 0 until press.indexOf("animate().translationY"))
        assertFalse("system का धीमा haptic नहीं", kv.contains("performHapticFeedback"))
        val kb = File(src, "com/dk/assistant/dkkb/DKTypewriterKeyboardView.kt").readText()
        val down = kb.substring(kb.indexOf("override fun onKeyDown(v: TypewriterKeyView)"))
        assertTrue("आवाज़ स्प्रिंग से पहले", down.indexOf("listener.onKeyDown(v.key)") < down.indexOf("wobbleCoil()"))
        val host = File(src, "com/dk/assistant/dkkb/DkPhotoHost.kt").readText()
        assertFalse(host.contains("performHapticFeedback"))
        val hp = File(src, "com/dk/assistant/dkkb/DkHaptics.kt").readText()
        assertTrue("कंपन अलग thread पर", hp.contains("newSingleThreadExecutor"))
        val snd = File(src, "com/dk/assistant/dkkb/DkKbSound.kt").readText()
        assertTrue("hardware जगा रहे (खाली loop)", snd.contains("R.raw.typewriter_silence") && snd.contains("0, -1, 1f"))
        assertTrue("उँगली उठी = रॉड छूटने की खटक", snd.contains("R.raw.typewriter_release"))
    }

    @Test fun keyUpPlaysReleaseLatch() {
        val ups = ArrayList<String>()
        val v = DKTypewriterKeyboardView(c, object : DKTypewriterKeyboardView.Listener { override fun onKeyUp(key: DkKey) { ups += key.label } })
        val a = Robolectric.buildActivity(android.app.Activity::class.java).setup().get()
        a.setContentView(v)
        val dm = v.resources.displayMetrics
        repeat(2) {
            v.measure(View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(dm.heightPixels, View.MeasureSpec.AT_MOST))
            v.layout(0, 0, v.measuredWidth, v.measuredHeight)
        }
        idle()
        val k = v.keys.first { it.key.label == "t" }
        touch(k, MotionEvent.ACTION_DOWN)
        assertTrue(ups.isEmpty())
        touch(k, MotionEvent.ACTION_UP)
        assertEquals(listOf("t"), ups)
    }

    // ---- आवाज़ें: कान में न चुभें (5 kHz से ऊपर की ताक़त कम)

    private val raw get() = listOf(File("src/main/res/raw"), File("app/src/main/res/raw")).first { it.isDirectory }

    private fun samples(f: File): Pair<Int, DoubleArray> {
        val b = ByteBuffer.wrap(f.readBytes()).order(ByteOrder.LITTLE_ENDIAN)
        val tag = { n: Int -> String(ByteArray(n).also { b.get(it) }, Charsets.US_ASCII) }
        tag(4); b.int; tag(4)
        var rate = 0; var data = DoubleArray(0)
        while (b.remaining() >= 8) {
            val id = tag(4); val size = b.int; val start = b.position()
            if (id == "fmt ") { b.short; b.short; rate = b.int }
            if (id == "data") data = DoubleArray(size / 2) { b.short / 32768.0 }
            b.position(start + size + (size and 1))
        }
        return rate to data
    }

    /** 5 kHz से ऊपर की ताक़त का हिस्सा (सीधा DFT, 2048 नमूने) */
    private fun highShare(rate: Int, x: DoubleArray): Double {
        val n = minOf(2048, x.size)
        var hi = 0.0; var all = 0.0
        for (k in 1 until n / 2) {
            var re = 0.0; var im = 0.0
            for (t in 0 until n) { val a = 2 * Math.PI * k * t / n; re += x[t] * Math.cos(a); im -= x[t] * Math.sin(a) }
            val p = re * re + im * im
            all += p
            if (k.toDouble() * rate / n > 5000) hi += p
        }
        return hi / all
    }

    @Test fun keySoundsAreNotPiercing() {
        for (n in listOf("typewriter_key", "typewriter_key_2", "typewriter_key_3", "typewriter_key_4", "typewriter_space", "typewriter_backspace", "typewriter_release", "typewriter_return_bell")) {
            val (rate, x) = samples(File(raw, "$n.wav"))
            assertEquals("$n: 48 kHz (फ़ोन की अपनी दर, बदलने में देर नहीं)", 48000, rate)
            val s = highShare(rate, x)
            assertTrue("$n: 5 kHz से ऊपर ${(s * 100).toInt()}% (चुभने वाला हिस्सा) < 25%", s < 0.25)
        }
        val (_, sil) = samples(File(raw, "typewriter_silence.wav"))
        assertTrue("खाली loop सच में खाली", sil.isNotEmpty() && sil.all { it == 0.0 })
    }
}
