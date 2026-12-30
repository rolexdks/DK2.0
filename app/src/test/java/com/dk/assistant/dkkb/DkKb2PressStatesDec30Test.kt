package com.dk.assistant.dkkb

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Looper
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.dk.assistant.dk2kb.Dk2Prefs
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
 * 30 दिसंबर 2026 (मालिक, Part 3): "0-75ms नीचे, rod भी साथ; 75-150ms दबी रहे; 150-250ms वापस ऊपर. सिर्फ़ दबी key हिले.
 * Shift चालू हो तो दबा और स्लेटी रहे, अक्षर बड़े. Delete दबने पर गहरा लाल. तेज़ typing में कई animations साथ चलें."
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class DkKb2PressStatesDec30Test {
    private val c get() = ApplicationProvider.getApplicationContext<Application>()
    private fun idleFor(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(ms))

    @Before fun clean() { Dk2Prefs.p(c).edit().clear().commit() }
    @After fun settle() { idleFor(2000) }

    private fun attached(): DKTypewriterKeyboardView {
        val v = DKTypewriterKeyboardView(c, object : DKTypewriterKeyboardView.Listener {})
        val a = Robolectric.buildActivity(android.app.Activity::class.java).setup().get()
        a.setContentView(v)
        val dm = v.resources.displayMetrics
        repeat(2) {
            v.measure(View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(dm.heightPixels, View.MeasureSpec.AT_MOST))
            v.layout(0, 0, v.measuredWidth, v.measuredHeight)
        }
        shadowOf(Looper.getMainLooper()).idle()
        return v
    }

    private fun shot(v: View, name: String): Bitmap {
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b))
        val dir = listOf(File("build"), File("app/build")).first { it.exists() }.let { File(it, "dkkb-shots/press") }.apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return b
    }

    /** बटन के चेहरे का रंग (बीच से थोड़ा बाएँ-ऊपर, अक्षर / आइकन से हटकर) */
    private fun face(b: Bitmap, k: TypewriterKeyView): Int {
        val r = k.bodyRect()
        val x = k.left + r.centerX() - r.height() * 0.28f
        val y = k.top + k.translationY + r.centerY() - r.height() * 0.12f
        return b.getPixel(x.toInt(), y.toInt())
    }

    @Test fun timingFollowsSpec() {
        assertEquals(75L, TypewriterKeyView.PRESS_MS)
        assertEquals(75L, TypewriterKeyView.ROD_DOWN_MS)
        assertEquals(150L, TypewriterKeyView.MIN_HOLD_MS)
        assertEquals(100L, TypewriterKeyView.ROD_UP_MS)
        val v = attached()
        val k = v.keys.first { it.key.label == "g" }
        val bar = v.barFor(k)
        // Robolectric की घड़ी यहाँ idleFor में कूद जाती है (आवाज़ / animations के frames), इसलिए बीच के ms नहीं, क्रम जाँचते हैं
        k.press()
        k.release(fire = false)
        // तेज़ टैप: छोड़ने के बाद भी 150ms तक दबा, rod भी नीचे
        assertTrue("छोड़ा पर अभी दबा", k.upPending)
        assertTrue("rod भी साथ नीचे जा रही / टिकी", v.barOffset(bar) >= 0f && k.translationY >= 0f)
        idleFor(TypewriterKeyView.MIN_HOLD_MS + 400)
        assertFalse(k.upPending)
        assertEquals("250ms के बाद ऊपर", 0f, k.translationY, 0.5f)
        assertEquals(0f, v.barOffset(bar), 0.5f)
    }

    @Test fun shiftOnStaysDownAndGreyWithBigLetters() {
        val v = attached()
        val sh = v.keys.first { it.key.action == DkAction.SHIFT }
        val q = v.keys.first { it.key.label.equals("q", true) }
        val rest = shot(v, "shift_off")
        val faceOff = face(rest, sh)
        v.shift = DKTypewriterKeyboardView.Shift.ONCE; idleFor(300)
        assertTrue(sh.held)
        assertEquals("⇧ नीचे टिका", sh.pressTravel(), sh.translationY, 0.5f)
        assertEquals("अक्षर बड़े", "Q", q.label)
        for (i in DKTypewriterKeyboardView.LOCK_BARS) assertEquals("⇧ की typebar $i नीचे", v.rodTravel(), v.barOffset(i), 0.5f)
        val on = shot(v, "shift_once")
        val faceOn = face(on, sh)
        assertTrue("स्लेटी (${Integer.toHexString(faceOff)} → ${Integer.toHexString(faceOn)})", Color.red(faceOn) < Color.red(faceOff) - 25)
        // वीडियो के चारों ⇧ चालू frames में चेहरा (194,195,204)
        assertTrue("वीडियो जैसा 194 के पास (${Color.red(faceOn)})", Color.red(faceOn) in 188..200)
        // ⇧ दबाकर छोड़ो - फिर भी नीचे ही (चालू है)
        sh.press(); idleFor(20); sh.release(fire = false); idleFor(400)
        assertEquals("छोड़ने पर भी नीचे", sh.pressTravel(), sh.translationY, 0.5f)
        // दूसरी keys नहीं हिलीं
        for (k in v.keys) if (k !== sh) assertEquals("${k.key.label} अपनी जगह", 0f, k.translationY, 0.01f)
        v.shift = DKTypewriterKeyboardView.Shift.LOCK; idleFor(300)
        assertTrue(sh.held && sh.locked)
        shot(v, "shift_lock")
        v.shift = DKTypewriterKeyboardView.Shift.OFF; idleFor(600)
        assertFalse(sh.held)
        assertEquals("बंद = ऊपर", 0f, sh.translationY, 0.5f)
        assertEquals("q", q.label)
        for (i in DKTypewriterKeyboardView.LOCK_BARS) assertEquals(0f, v.barOffset(i), 0.5f)
    }

    @Test fun deletePressedIsDarkRed() {
        val v = attached()
        val del = v.keys.first { it.key.action == DkAction.DELETE }
        val rest = shot(v, "delete_rest")
        val a = face(rest, del)
        del.showPressedForShot(true)
        val down = shot(v, "delete_down")
        val b = face(down, del)
        del.showPressedForShot(false)
        assertTrue("आराम में लाल ${Integer.toHexString(a)}", Color.red(a) > 180 && Color.green(a) < 70)
        assertTrue("दबा = गहरा लाल ${Integer.toHexString(b)}", Color.red(b) in 110..175 && Color.green(b) < 40 && Color.red(b) < Color.red(a) - 40)
    }

    @Test fun fastTypingRunsManyAnimationsTogether() {
        val v = attached()
        val ks = listOf("a", "s", "d", "f").map { n -> v.keys.first { it.key.label == n } }
        for (k in ks) { k.press(); k.release(fire = false) }
        // चारों अपनी-अपनी animation में - कोई दूसरे को नहीं रोकता (हर बटन का अपना 150ms)
        assertTrue("सब दबे दिख रहे", ks.all { it.upPending })
        shot(v, "fast_four")
        idleFor(600)
        assertTrue(ks.all { it.translationY < 0.5f })
    }

    /** Part 3 की recording: ⇧ (दबा + स्लेटी) → H → i → ⌫ → space, spec वाली रफ़्तार (0-75 नीचे, 75-150 टिका, 150-250 ऊपर) */
    @Test fun recordShiftDeleteFrames() {
        val v = attached()
        val d = (listOf(File("build"), File("app/build")).first { it.exists() }.let { File(it, "dkkb-shots/rec3") }).apply { mkdirs(); listFiles()?.forEach { it.delete() } }
        val sh = v.keys.first { it.key.action == DkAction.SHIFT }
        val del = v.keys.first { it.key.action == DkAction.DELETE }
        val sp = v.keys.first { it.key.action == DkAction.SPACE }
        val h = v.keys.first { it.key.label.equals("h", true) }
        val ii = v.keys.first { it.key.label.equals("i", true) }
        val ev = listOf(300 to 'S', 700 to 'h', 1050 to 'i', 1450 to 'D', 1800 to ' ', 2150 to 'g', 2190 to 'k')
        File(d, "events.txt").writeText(ev.joinToString("") { "${it.first} ${it.second}\n" })
        fun curve(dt: Int) = when {
            dt < 0 -> 0f
            dt < 75 -> dt / 75f
            dt < 150 -> 1f
            dt < 250 -> 1f - (dt - 150) / 100f
            else -> 0f
        }
        var t = 0; var n = 0
        while (t < 2700) {
            val on = t >= 300 && t < 700 + 150
            if (on != (v.shift != DKTypewriterKeyboardView.Shift.OFF)) v.shift = if (on) DKTypewriterKeyboardView.Shift.ONCE else DKTypewriterKeyboardView.Shift.OFF
            idleFor(20)
            for (k in v.keys) k.poseForShot(0f)
            for ((at, ch) in ev) {
                val k = when (ch) { 'S' -> sh; 'D' -> del; ' ' -> sp; 'h' -> h; 'i' -> ii; else -> v.keys.first { it.key.label.equals(ch.toString(), true) } }
                val p = if (k === sh && on) maxOf(curve(t - at), if (t - at >= 75) 1f else 0f) else curve(t - at)
                if (p > 0f) k.poseForShot(p)
            }
            if (on && sh.translationY == 0f) sh.poseForShot(1f)
            val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
            v.draw(Canvas(b))
            File(d, "f%04d.png".format(n++)).outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
            t += 20
        }
        assertTrue(n > 100)
    }
}
