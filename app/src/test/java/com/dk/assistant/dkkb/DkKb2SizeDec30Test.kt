package com.dk.assistant.dkkb

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.dk.assistant.dk2kb.Dk2Prefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * 30 दिसंबर 2026 (मालिक: "Keyboard Size slider 100%–197%... पूरा कीबोर्ड एक ही scale से; ऊपर की पट्टी हमेशा पूरी
 * चौड़ाई; key पिचकी न दिखें; Touch area भी scale से"; "Background ≈ #DFE0E5"; वीडियो जैसा धातु का ".").
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class DkKb2SizeDec30Test {
    private val c get() = ApplicationProvider.getApplicationContext<Application>()

    @Before fun clean() { Dk2Prefs.p(c).edit().clear().commit() }

    private fun view(size: Int = DkKbLayout.SIZE_MAX): DKTypewriterKeyboardView {
        val v = DKTypewriterKeyboardView(c, object : DKTypewriterKeyboardView.Listener {})
        v.sizePct = size
        val dm = v.resources.displayMetrics
        repeat(2) {
            v.measure(View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(dm.heightPixels, View.MeasureSpec.AT_MOST))
            v.layout(0, 0, v.measuredWidth, v.measuredHeight)
        }
        return v
    }

    private fun shot(v: View, name: String): Bitmap {
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b))
        val dir = listOf(File("build"), File("app/build")).first { it.exists() }.let { File(it, "dkkb-shots/size") }.apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return b
    }

    @Test fun fitFollowsSpec() {
        assertEquals(DkKbLayout.VIDEO_FIT, DkKbLayout.fit(197), 1e-4f)
        assertEquals("100% = लगभग आधी", 0.5f, DkKbLayout.fit(100) / DkKbLayout.VIDEO_FIT, 0.02f)
        assertEquals("150% = लगभग तीन-चौथाई", 0.76f, DkKbLayout.fit(150) / DkKbLayout.VIDEO_FIT, 0.02f)
        assertEquals(DkKbLayout.fit(100), DkKbLayout.fit(50), 0f)
        assertEquals(DkKbLayout.fit(197), DkKbLayout.fit(300), 0f)
    }

    @Test fun phoneStartsAtFullSize() {
        assertEquals(DkKbLayout.SIZE_MAX, Dk2Prefs.size(c))
        Dk2Prefs.setInt(c, Dk2Prefs.SIZE, 140)
        assertEquals(140, Dk2Prefs.size(c))
    }

    @Test fun wholeKeyboardScalesTogetherAndStaysCentered() {
        val big = view(197)
        val small = view(100)
        val s = small.chassisW / big.chassisW
        assertEquals(DkKbLayout.fit(100) / DkKbLayout.fit(197), s, 0.01f)
        // ऊँचाई उसी अनुपात में, पट्टी उतनी ही ऊँची
        assertEquals(s, small.chassisH / big.chassisH.toFloat(), 0.02f)
        assertEquals(big.toolbarH, small.toolbarH)
        assertEquals(big.width, small.width)
        // बीच में
        assertEquals((small.width - small.chassisW) / 2f, small.chassisX, 0.5f)
        // बटन chassis के नाप में एक ही जगह - रॉड बटन के नीचे वहीं
        for (n in listOf("q", "e", "m", "p")) {
            val a = big.keyChassis(big.keys.first { it.key.label == n }); val b = small.keyChassis(small.keys.first { it.key.label == n })
            assertEquals("$n x", a[0], b[0], 4f); assertEquals("$n y", a[1], b[1], 4f)
        }
        // बटन भी उसी scale से, गोल ही (पिचके नहीं)
        val eb = big.keys.first { it.key.label == "e" }; val es = small.keys.first { it.key.label == "e" }
        assertEquals(s, es.diameter / eb.diameter, 0.02f)
        assertEquals(s, es.pressTravel() / eb.pressTravel(), 0.02f)
        assertEquals(s, small.rodTravel() / big.rodTravel(), 0.02f)
        shot(big, "size_197")
        shot(view(150), "size_150")
        shot(small, "size_100")
    }

    @Test fun touchAreaScalesAndEdgesStillReachScreenEdge() {
        val v = view(120)
        for (r in 0..3) {
            val row = v.keys.filter { it.cell.row == r }.sortedBy { it.cell.left }
            assertEquals("पंक्ति $r बाएँ किनारे तक", 0f, row.first().cell.left, 0.5f)
            assertEquals("पंक्ति $r दाएँ किनारे तक", v.width.toFloat(), row.last().cell.right, 0.5f)
            for (k in row) assertTrue(k.cell.artLeft >= v.chassisX - 0.5f && k.cell.artRight <= v.chassisX + v.chassisW + 0.5f)
        }
    }

    @Test fun pressedRodsMoveInsideTheScaledBlock() {
        val v = view(130)
        val rest = shot(v, "size_130_rest")
        val e = v.keys.first { it.key.label == "e" }
        e.showPressedForShot(true)
        val down = shot(v, "size_130_e")
        val bx = v.chassisX + DKTypewriterKeyboardView.BAR_X[v.barFor(e)] * v.chassisW / 1240f
        val sy = v.chassisH / 719f
        var diff = 0
        for (y in (v.toolbarH + 25 * sy).toInt()..(v.toolbarH + 90 * sy).toInt()) for (dx in -4..4) {
            val p = rest.getPixel((bx + dx).toInt(), y); val q = down.getPixel((bx + dx).toInt(), y)
            if (kotlin.math.abs(Color.red(p) - Color.red(q)) > 20) diff++
        }
        assertTrue("e की typebar block के अंदर हिली ($diff)", diff > 5)
    }

    @Test fun backgroundIsVideoGrey() {
        val v = view()
        val b = shot(v, "bg")
        val p = b.getPixel(4, v.toolbarH + v.chassisH - 4)
        assertEquals(0xDF.toFloat(), Color.red(p).toFloat(), 4f); assertEquals(0xE0.toFloat(), Color.green(p).toFloat(), 4f); assertEquals(0xE5.toFloat(), Color.blue(p).toFloat(), 4f)
    }

    @Test fun periodIsMetalKey() {
        val v = view()
        val dot = v.keys.first { it.key.label == "." }
        val q = v.keys.first { it.key.label == "q" }
        // 30 दिसंबर 2026 (मालिक: नया वीडियो): वीडियो में "." सफ़ेद गोल बटन है - धातु वाला assert बदला
        assertTrue(!dot.metal)
        assertTrue(!q.metal)
        val b = shot(v, "metal_dot")
        val db = dot.bodyRect(); val qb = q.bodyRect()
        val pd = b.getPixel(dot.left + (db.centerX() - dot.diameter * 0.2f).toInt(), dot.top + (db.centerY() - dot.diameter * 0.2f).toInt())
        val pq = b.getPixel(q.left + (qb.centerX() - q.diameter * 0.2f).toInt(), q.top + (qb.centerY() - q.diameter * 0.2f).toInt())
        assertTrue("'.' भी अक्षरों जैसा सफ़ेद ${Integer.toHexString(pd)}", Color.red(pd) > 215)
        assertTrue("अक्षर सफ़ेद ${Integer.toHexString(pq)}", Color.red(pq) > 225)
    }

    @Test fun sliderChangesSizeLive() {
        val h = DkPhotoHost(c, object : DkPhotoHost.Ime {
            override fun ic(): android.view.inputmethod.InputConnection? = null
            override fun info(): android.view.inputmethod.EditorInfo? = null
            override fun pickIme() = Unit
        })
        org.robolectric.Robolectric.buildActivity(android.app.Activity::class.java).setup().get().setContentView(h)
        val dm = c.resources.displayMetrics
        fun lay() = repeat(2) {
            h.measure(View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(dm.heightPixels, View.MeasureSpec.AT_MOST))
            h.layout(0, 0, h.measuredWidth, h.measuredHeight)
        }
        lay()
        val w0 = h.kb.chassisW
        h.panel.sizeSlider.progress = 120 - DkKbLayout.SIZE_MIN
        assertEquals(120, Dk2Prefs.size(c))
        assertEquals(120, h.kb.sizePct)
        lay()
        assertTrue("छोटा हुआ", h.kb.chassisW < w0 * 0.7f)
        assertEquals(dm.widthPixels, h.kb.width)
    }
}
