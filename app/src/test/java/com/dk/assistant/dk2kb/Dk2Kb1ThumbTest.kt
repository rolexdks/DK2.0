package com.dk.assistant.dk2kb

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.dk.assistant.typewriter.TwKey
import com.dk.assistant.typewriter.TwKeyboardView
import com.dk.assistant.typewriter.TwSize
import com.dk.assistant.typewriter.TwZone
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * 11 दिसंबर 2026: थीम कार्ड की DK कीबोर्ड 1 वाली तस्वीर उसके असली view (सिर्फ़ पढ़कर) से -> build/dk2-shots/kb1_full.png.
 * उससे tools/dk2kb_assets/kb1_thumb.py छोटी WebP (assets/kb2/kb1_thumb.webp) बनाता है. KB1 का कोई code नहीं बदला.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class Dk2Kb1ThumbTest {
    @Test fun renderKb1AndThumbAssetLoads() {
        val c = ApplicationProvider.getApplicationContext<Application>()
        val v = TwKeyboardView(c, object : TwKeyboardView.Listener {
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
        val dm = v.resources.displayMetrics
        val w = dm.widthPixels / dm.density; val h = dm.heightPixels / dm.density
        v.setScreen(h)
        v.limits = TwSize.limits(w, h, 4)
        v.size = TwSize.default(w, h, false, false, 4)
        v.measure(View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(dm.heightPixels, View.MeasureSpec.AT_MOST))
        v.layout(0, 0, v.measuredWidth, v.measuredHeight)
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b))
        val dir = listOf(File("build"), File("app/build")).first { it.exists() }.let { File(it, "dk2-shots") }.apply { mkdirs() }
        File(dir, "kb1_full.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(File(dir, "kb1_full.png").length() > 1000)
        val t = Dk2Thumb.kb1Bitmap(c)
        assertNotNull("assets/kb2/kb1_thumb.webp", t)
        assertTrue(t!!.width >= 300)
    }
}
