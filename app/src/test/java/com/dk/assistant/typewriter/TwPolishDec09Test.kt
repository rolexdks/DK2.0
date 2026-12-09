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

    @Test fun typingStripHidesLanguageAndSettings() {
        val r = TwRect(0f, 0f, 1000f, 100f)
        val full = TwStrip(r)
        val typing = TwStrip(r, hide = 1f)
        assertTrue(full.sideButtons)
        assertFalse(typing.sideButtons)
        assertTrue("सुझाव की जगह चौड़ी", typing.center.w > full.center.w + 300f)
        val zones = (0 until 1000 step 5).mapNotNull { typing.zone(it.toFloat(), 50f) }.toSet()
        assertFalse(zones.contains(TwZone.LANGUAGE))
        assertFalse(zones.contains(TwZone.SETTINGS))
        assertFalse(zones.contains(TwZone.KEYBOARD))
        assertTrue(zones.containsAll(listOf(TwZone.CENTER, TwZone.CLEAR, TwZone.GHOST)))
        // पूरी पट्टी में सब वापस
        val all = (0 until 1000 step 5).mapNotNull { full.zone(it.toFloat(), 50f) }.toSet()
        assertTrue(all.containsAll(listOf(TwZone.KEYBOARD, TwZone.LANGUAGE, TwZone.SETTINGS, TwZone.CENTER, TwZone.CLEAR, TwZone.GHOST)))
    }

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

    @Test fun hapticLevelsAndFlags() {
        assertEquals(listOf("off", "light", "medium", "strong"), TwHaptic.Level.values().map { it.id })
        assertEquals(TwHaptic.Level.MEDIUM, TwHaptic.Level.of(null))
        val l = TwHaptic.spec(TwHaptic.Level.LIGHT); val m = TwHaptic.spec(TwHaptic.Level.MEDIUM); val s = TwHaptic.spec(TwHaptic.Level.STRONG)
        assertTrue(l.first < m.first && m.first < s.first)
        assertTrue(l.second < m.second && m.second < s.second)
        assertEquals(255, s.second)
        assertEquals(HapticFeedbackConstants.KEYBOARD_TAP, TwHaptic.viewConst(TwHaptic.Level.MEDIUM))
        @Suppress("DEPRECATION")
        val global = HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING
        assertTrue(TwHaptic.viewFlags(30) and global != 0)
        assertTrue(TwHaptic.viewFlags(34) and HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING != 0)
    }

    @Test fun tapVibratesMotorAndView() {
        val h = TwHaptic(ctx)
        h.level = TwHaptic.Level.STRONG
        val v = View(ctx)
        h.tap(v)
        assertEquals(true, h.lastMotor)
        val sv = Shadows.shadowOf(ctx.getSystemService(Vibrator::class.java))
        assertTrue("मोटर चली", sv.isVibrating || sv.milliseconds > 0)
        // बंद = कुछ नहीं
        val off = TwHaptic(ctx)
        off.level = TwHaptic.Level.OFF
        off.tap(v)
        assertEquals(null, off.lastMotor)
        assertTrue("सब ठीक = कोई कारण नहीं", h.diagnose().isEmpty())
        assertTrue("बंद = कारण बताओ", off.diagnose().isNotEmpty())
    }

    // ---------- असली view: टाइपिंग में पट्टी छोटी, लहर सिर्फ़ भूत में ----------

    private fun view(): TwKeyboardView = TwKeyboardView(ctx, object : TwKeyboardView.Listener {
        override fun onKey(k: TwKey) = Unit
        override fun onText(t: String) = Unit
        override fun onDeleteRepeat() = Unit
        override fun onCursor(steps: Int) = Unit
        override fun onSwipeWord(path: String) = Unit
        override fun onZone(z: TwZone, slot: Int, long: Boolean) = Unit
        override fun onSpaceLong() = Unit
        override fun onQuick(item: TwKeyboardView.Quick) = Unit
        override fun onOneHand(action: Int) = Unit
        override fun onResizeDone(s: TwSize) = Unit
        override fun onResizeReset(): TwSize = TwSize(260f)
        override fun press(k: TwKey) = Unit
    })

    private fun render(v: TwKeyboardView): Bitmap {
        val dm = v.resources.displayMetrics
        val w = dm.widthPixels / dm.density; val h = dm.heightPixels / dm.density
        v.setScreen(h)
        v.limits = TwSize.limits(w, h, 4)
        v.size = TwSize.default(w, h, false, false, 4)
        v.measure(View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(dm.heightPixels, View.MeasureSpec.AT_MOST))
        v.layout(0, 0, v.measuredWidth, v.measuredHeight)
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b))
        return b
    }

    private fun save(b: Bitmap, name: String) {
        val dir = listOf(File("build"), File("app/build")).first { it.exists() }.let { File(it, "tw-shots") }.apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** पट्टी के बीच वाले हिस्से में गहरे (स्याही) पिक्सल गिनो */
    private fun inkInCenter(v: TwKeyboardView, b: Bitmap): Int {
        val s = TwStrip(v.geometry().strip)
        val c = s.center
        var n = 0
        val x0 = (v.kb.left + c.l + c.w * 0.3f).toInt(); val x1 = (v.kb.left + c.r - c.w * 0.3f).toInt()
        val y0 = (v.kb.top + c.t + c.h * 0.2f).toInt(); val y1 = (v.kb.top + c.b - c.h * 0.2f).toInt()
        for (x in x0 until x1) for (y in y0 until y1) if (TwTheme.luminance(b.getPixel(x, y)) < 0.2) n++
        return n
    }

    @Test fun squiggleOnlyWhenGhostOn() {
        val v = view()
        v.suggestions = emptyList()
        val off = render(v)
        assertEquals("भूत बंद = लहर नहीं", 0, inkInCenter(v, off))
        v.ghostOn = true
        v.ghostLevel = 0.6f
        val on = render(v)
        save(on, "phone_ghost_wave")
        assertTrue("भूत चालू = लहर", inkInCenter(v, on) > 20)
        v.ghostOn = false
        assertEquals("भूत बंद होते ही गायब", 0, inkInCenter(v, render(v)))
    }

    @Test fun pressingKeyEntersTypingThenComesBack() {
        val v = view()
        v.suggestions = listOf("Hello", "Help", "Here")
        render(v)
        assertFalse(v.typing)
        val g = v.geometry()
        val k = g.keys.first { it.key.label == "g" }
        val x = v.kb.left + k.cap.cx; val y = v.kb.top + k.cap.cy
        val t = SystemClock.uptimeMillis()
        v.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0))
        v.dispatchTouchEvent(MotionEvent.obtain(t, t + 30, MotionEvent.ACTION_UP, x, y, 0))
        assertTrue("टाइपिंग शुरू", v.typing)
        ShadowSystemClock.advanceBy(Duration.ofMillis(400))
        save(render(v), "phone_typing_strip")
        assertEquals(1f, v.hideNow(), 0.001f)
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(TwKeyboardView.TYPING_IDLE_MS + 100))
        assertFalse("रुकते ही सब बटन वापस", v.typing)
        ShadowSystemClock.advanceBy(Duration.ofMillis(400))
        assertNotEquals(1f, v.hideNow())
    }
}
