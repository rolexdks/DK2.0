package com.dk.assistant.dkkb

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.dk.assistant.dk2kb.Dk2Prefs
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 30 दिसंबर 2026 (मालिक: "video ke har button ko dabakar dekho - rod kitna jata hai, button kitna dabta hai, slider par size, rang/ring sab same"):
 * 720px चौड़ी स्क्रीन (वीडियो जितनी) पर वीडियो से नापे अंक -
 * 197%: हुकों का फैलाव 430.5px, 152%: 333.5px, 126%: 276px, 100%: 218.5px; हर डंडी ~6px नीचे (झुकती नहीं), बटन ~6px नीचे;
 * चेहरा (229,230,237), दबने पर (192,193,202); A → typebar 15; "." सफ़ेद.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h576dp-xhdpi")
class DkKb2VideoMatchDec30Test {
    private val c get() = ApplicationProvider.getApplicationContext<Application>()
    @Before fun clean() { Dk2Prefs.p(c).edit().clear().commit() }

    private fun view(size: Int): DKTypewriterKeyboardView {
        val v = DKTypewriterKeyboardView(c, object : DKTypewriterKeyboardView.Listener {})
        v.sizePct = size
        val dm = v.resources.displayMetrics
        repeat(2) {
            v.measure(View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(dm.heightPixels, View.MeasureSpec.AT_MOST))
            v.layout(0, 0, v.measuredWidth, v.measuredHeight)
        }
        return v
    }
    private fun shot(v: View): Bitmap = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888).also { v.draw(Canvas(it)) }
    private fun key(v: DKTypewriterKeyboardView, l: String) = v.keys.first { it.key.label == l }

    @Test fun sliderSizeMatchesVideo() {
        // q (सबसे बाईं डंडी 16) से p (डंडी 0) के बटनों के बीच की दूरी - वीडियो के हुकों के फैलाव जितनी (16 खाने)
        for ((s, span) in listOf(197 to 430.5f, 152 to 333.5f, 126 to 276f, 100 to 218.5f)) {
            val v = view(s)
            val q = key(v, "q"); val p = key(v, "p")
            val qx = q.left + q.bodyRect().centerX(); val px = p.left + p.bodyRect().centerX()
            // वीडियो में q-p बटनों की दूरी = 642px (197% पर) = फैलाव × 1.491
            assertEquals("$s%", span * 642f / 430.5f, px - qx, span * 0.02f)
        }
    }

    @Test fun rodAndKeyTravelLikeVideo() {
        val v = view(197)
        assertEquals("डंडी ~6px", 6f, v.rodTravel(), 0.4f)
        assertEquals("बटन ~6px", 6f, key(v, "e").pressTravel(), 0.4f)
    }

    @Test fun aPullsBar15() {
        assertArrayEquals(intArrayOf(15), view(197).barsFor(key(view(197), "a")))
    }

    @Test fun faceColorAndWhiteDot() {
        val v = view(197)
        val b = shot(v)
        for (l in listOf("w", ".")) {
            val k = key(v, l); val r = k.bodyRect()
            val px = b.getPixel(k.left + (r.centerX() - k.diameter * 0.2f).toInt(), k.top + (r.centerY() - k.diameter * 0.2f).toInt())
            assertEquals("$l चेहरा वीडियो जैसा ${Integer.toHexString(px)}", 229f, Color.red(px).toFloat(), 5f)
        }
        assertTrue(!key(v, ".").metal)
    }
}
