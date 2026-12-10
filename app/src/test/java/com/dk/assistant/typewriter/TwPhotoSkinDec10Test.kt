package com.dk.assistant.typewriter

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * 10 दिसंबर 2026 (मालिक: "keyboard वैसा ही दिखे जैसा chrome render की image में - बटन और mechanism वैसे ही"):
 * मोती-सफ़ेद रंग पर render से बनी असली तस्वीरें (प्लेट, क्रोम बटन, लाल ⌫). तस्वीरें build/tw-shots/ में.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class TwPhotoSkinDec10Test {
    private val ctx get() = ApplicationProvider.getApplicationContext<Application>()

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

    private fun shot(v: TwKeyboardView, name: String): Bitmap {
        val dm = v.resources.displayMetrics
        val w = dm.widthPixels / dm.density
        val h = dm.heightPixels / dm.density
        v.setScreen(h)
        v.limits = TwSize.limits(w, h, 4)
        v.size = TwSize.default(w, h, false, false, 4)
        v.suggestions = listOf("Hello", "Help", "Here")
        v.measure(View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(dm.heightPixels, View.MeasureSpec.AT_MOST))
        v.layout(0, 0, v.measuredWidth, v.measuredHeight)
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b))
        val dir = listOf(File("build"), File("app/build")).first { it.exists() }.let { File(it, "tw-shots") }.apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return b
    }

    @Test fun skinAssetsLoad() {
        val s = TwSkin.load(ctx)
        assertNotNull("skin तस्वीरें", s)
        assertTrue(s!!.plate.width > 1000 && s.round.width > 100)
    }

    @Test fun pearlUsesPhotoSkin() {
        val v = view()
        v.photoSkin = true
        val b = shot(v, "photo_skin_phone")
        val g = v.geometry()
        assertTrue("photo geometry", g.photo)
        // बटनों के बीच का स्टील उजला (render जैसा चमकदार), काला नहीं
        val q = g.keys.first { it.key.label == "q" }
        val w = g.keys.first { it.key.label == "w" }
        val a = g.keys.first { it.key.label == "a" }
        val sy = (v.kb.top + (q.cap.b + a.cap.t) / 2f).toInt()
        val xs = (v.kb.left + q.cap.cx).toInt()..(v.kb.left + w.cap.cx).toInt()
        val lum = xs.map { TwTheme.luminance(b.getPixel(it, sy)) }.average()
        assertTrue("स्टील $lum", lum > 0.3)
        val face = b.getPixel((v.kb.left + q.cap.cx + q.cap.w * 0.3f).toInt(), (v.kb.top + q.cap.cy + q.cap.h * 0.25f).toInt())
        assertTrue("बटन ${Integer.toHexString(face)}", TwTheme.luminance(face) > 0.4)
        val del = g.keys.first { it.key.kind == TwKind.DELETE }
        val cells = (0 until 40).flatMap { i -> (0 until 20).map { j -> Pair(i, j) } }
        val reds = cells.count { (i, j) ->
            val px = b.getPixel((v.kb.left + del.cap.l + del.cap.w * (i + 0.5f) / 40f).toInt(), (v.kb.top + del.cap.t + del.cap.h * (j + 0.5f) / 20f).toInt())
            (px shr 16 and 0xFF) > 2 * (px shr 8 and 0xFF)
        }
        assertTrue("लाल ⌫ $reds", reds > cells.size / 4)
    }

    @Test fun otherThemesAndOffStayVector() {
        val v = view()
        v.photoSkin = false
        shot(v, "photo_skin_off")
        assertFalse(v.geometry().photo)
        v.photoSkin = true
        v.theme = TwTheme.preset(TwTheme.BLACK)
        shot(v, "photo_skin_black_theme")
        assertFalse("काले रंग पर vector", v.geometry().photo)
    }
}
