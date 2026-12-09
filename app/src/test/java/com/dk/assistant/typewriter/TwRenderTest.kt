package com.dk.assistant.typewriter

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSystemClock
import java.io.File
import java.time.Duration

/**
 * 9 दिसंबर 2026 (मालिक: "तस्वीर जैसा हूबहू, फ़ोन और टैबलेट दोनों पर जाँचो"): असली TwKeyboardView को रेंडर करके
 * फ़ोन / टैबलेट x खड़ा / लेटा, Resize मोड, दबा हुआ बटन, थीम - तस्वीरें build/tw-shots/ में (आँख से जाँचने के लिए).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class TwRenderTest {
    private val events = ArrayList<String>()

    private fun view(): TwKeyboardView {
        val c = ApplicationProvider.getApplicationContext<Application>()
        return TwKeyboardView(c, object : TwKeyboardView.Listener {
            override fun onKey(k: TwKey) { events.add("key:${k.label}") }
            override fun onText(t: String) { events.add("text:$t") }
            override fun onDeleteRepeat() = Unit
            override fun onCursor(steps: Int) = Unit
            override fun onSwipeWord(path: String) = Unit
            override fun onZone(z: TwZone, slot: Int, long: Boolean) { events.add("zone:$z") }
            override fun onSpaceLong() = Unit
            override fun onQuick(item: TwKeyboardView.Quick) = Unit
            override fun onOneHand(action: Int) = Unit
            override fun onResizeDone(s: TwSize) { events.add("done:${s.save()}") }
            override fun onResizeReset(): TwSize = TwSize(260f)
            override fun press(k: TwKey) { events.add("press:${k.label}") }
        })
    }

    private fun layout(v: View) {
        val dm = v.resources.displayMetrics
        v.measure(View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(dm.heightPixels, View.MeasureSpec.AT_MOST))
        v.layout(0, 0, v.measuredWidth, v.measuredHeight)
    }

    private fun shot(v: View, name: String): Bitmap {
        layout(v)
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b))
        val dir = listOf(File("build"), File("app/build")).first { it.exists() }.let { File(it, "tw-shots") }.apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return b
    }

    private fun setup(v: TwKeyboardView, tablet: Boolean, land: Boolean) {
        val dm = v.resources.displayMetrics
        val w = dm.widthPixels / dm.density; val h = dm.heightPixels / dm.density
        v.setScreen(h)
        v.limits = TwSize.limits(w, h, 4)
        v.size = TwSize.default(w, h, tablet, land, 4)
        v.navInset = (24 * dm.density).toInt()
        v.suggestions = listOf("Hello", "Help", "Here")
    }

    /** बटन के बीच वाला पिक्सल पृष्ठभूमि (बीच) से उजला = मोती बटन बना */
    private fun checkKeys(v: TwKeyboardView, b: Bitmap) {
        val g = v.geometry()
        val q = g.keys.first { it.key.label == "q" }
        val px = b.getPixel((v.kb.left + q.cap.cx).toInt(), (v.kb.top + q.cap.t + q.cap.h * 0.25f).toInt())
        assertTrue("बटन का रंग ${Integer.toHexString(px)}", TwTheme.luminance(px) > 0.5)
        val del = g.keys.first { it.key.kind == TwKind.DELETE }
        val dpx = b.getPixel((v.kb.left + del.cap.cx).toInt(), (v.kb.top + del.cap.t + del.cap.h * 0.2f).toInt())
        assertTrue("⌫ लाल ${Integer.toHexString(dpx)}", ((dpx shr 16) and 0xFF) > 2 * ((dpx shr 8) and 0xFF))
        // कीबोर्ड नेविगेशन-पट्टी के ऊपर (नीचे से कटे नहीं)
        assertTrue(v.kb.bottom <= v.height - v.navInset + 0.5f)
        assertTrue("छूने का खाना ${g.minTouchDp()}", g.minTouchDp() >= TwSize.MIN_KEY_W_DP - 0.5f)
    }

    @Test @Config(qualifiers = "w411dp-h891dp-xxhdpi") fun phonePortrait() {
        val v = view(); setup(v, false, false)
        val b = shot(v, "phone_portrait"); checkKeys(v, b)
        assertEquals(v.width.toFloat(), v.kb.width(), 1f)
    }

    @Test @Config(qualifiers = "w891dp-h411dp-land-xxhdpi") fun phoneLandscape() {
        val v = view(); setup(v, false, true)
        checkKeys(v, shot(v, "phone_landscape"))
    }

    @Test @Config(qualifiers = "w800dp-h1280dp-xhdpi") fun tabletPortrait() {
        val v = view(); setup(v, true, false)
        checkKeys(v, shot(v, "tablet_portrait"))
    }

    @Test @Config(qualifiers = "w1280dp-h800dp-land-xhdpi") fun tabletLandscape() {
        val v = view(); setup(v, true, true)
        checkKeys(v, shot(v, "tablet_landscape"))
        v.split = true; v.rows = TwLayouts.rows(TwLang.EN, TwPage.LETTERS, false, split = true)
        checkKeys(v, shot(v, "tablet_landscape_split"))
    }

    @Test @Config(qualifiers = "w411dp-h891dp-xxhdpi") fun pressedKeyMovesDown() {
        val v = view(); setup(v, false, false)
        val before = shot(v, "phone_before_press")
        val g = v.geometry()
        val k = g.keys.first { it.key.label == "g" }
        val x = v.kb.left + k.cap.cx; val y = v.kb.top + k.cap.cy
        val t = SystemClock.uptimeMillis()
        v.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0))
        ShadowSystemClock.advanceBy(Duration.ofMillis(120))
        val after = shot(v, "phone_pressed_g")
        var diff = 0
        for (yy in (y - k.cap.h).toInt()..(y + k.cap.h).toInt()) for (xx in (x - k.cap.w).toInt()..(x + k.cap.w).toInt())
            if (before.getPixel(xx, yy) != after.getPixel(xx, yy)) diff++
        assertTrue("दबा बटन नहीं बदला", diff > 200)
        val t2 = SystemClock.uptimeMillis()
        v.dispatchTouchEvent(MotionEvent.obtain(t, t2, MotionEvent.ACTION_UP, x, y, 0))
        assertTrue(events.toString(), events.any { it == "key:g" } && events.any { it == "press:g" })
        ShadowSystemClock.advanceBy(Duration.ofMillis(400))
        shot(v, "phone_released_g")
    }

    @Test @Config(qualifiers = "w411dp-h891dp-xxhdpi") fun stripZones() {
        val v = view(); setup(v, false, false); layout(v)
        val g = v.geometry()
        val s = TwStrip(g.strip)
        val t = SystemClock.uptimeMillis()
        for (r in listOf(s.ghost, s.settings, s.clear, s.language)) {
            val x = v.kb.left + r.cx; val y = v.kb.top + r.cy
            v.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0))
            v.dispatchTouchEvent(MotionEvent.obtain(t, t + 40, MotionEvent.ACTION_UP, x, y, 0))
        }
        assertTrue(events.toString(), listOf("zone:GHOST", "zone:SETTINGS", "zone:CLEAR", "zone:LANGUAGE").all { it in events })
        v.ghostOn = true; v.ghostLevel = 0.7f; v.center = TwKeyboardView.Center.GHOST
        shot(v, "phone_ghost_listening")
        v.openQuick(); shot(v, "phone_quick_menu"); v.closeQuick()
    }

    @Test @Config(qualifiers = "w411dp-h891dp-xxhdpi") fun resizeMode() {
        val v = view(); setup(v, false, false)
        v.startResize()
        shot(v, "phone_resize")
        assertTrue(v.resizing)
        v.stopResize(true)
        assertTrue(!v.resizing)
        // छोटे से छोटा आकार भी साफ़ बने
        v.size = TwSize(v.limits.minH, v.limits.minWFrac, -1f, 0f)
        checkKeys(v, shot(v, "phone_min_size_left"))
    }

    @Test @Config(qualifiers = "w411dp-h891dp-xxhdpi") fun themesAndLanguages() {
        val v = view(); setup(v, false, false)
        for (id in listOf(TwTheme.BLACK, TwTheme.VINTAGE)) { v.theme = TwTheme.preset(id); shot(v, "phone_theme_$id") }
        v.theme = TwTheme.preset(TwTheme.PEARL).dark(); shot(v, "phone_theme_pearl_dark")
        v.theme = TwTheme.preset(TwTheme.PEARL)
        v.rows = TwLayouts.rows(TwLang.HI, TwPage.LETTERS, false); v.langTitle = TwLang.HI.title
        shot(v, "phone_hindi")
        v.rows = TwLayouts.rows(TwLang.EN, TwPage.LETTERS, false, numberRow = true); v.langTitle = "English"
        v.size = v.size.copy(heightDp = v.size.heightDp * 1.2f)
        shot(v, "phone_number_row")
    }
}
