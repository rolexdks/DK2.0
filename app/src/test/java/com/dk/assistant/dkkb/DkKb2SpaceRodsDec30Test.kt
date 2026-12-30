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
 * 30 दिसंबर 2026 (मालिक: "Space की rod 3 और 11 वाली video जैसी mechanism तस्वीर बनाओ"): Space दबाने पर वीडियो की तरह
 * typebar 3 और 11 से नीचे hinge bracket तक की सीधी डंडियाँ नीचे आएँ; पुरानी 6 / 13 वाली नहीं.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class DkKb2SpaceRodsDec30Test {
    private val c get() = ApplicationProvider.getApplicationContext<Application>()

    @Before fun clean() { Dk2Prefs.p(c).edit().clear().commit() }

    private fun view(): DKTypewriterKeyboardView {
        val v = DKTypewriterKeyboardView(c, object : DKTypewriterKeyboardView.Listener {})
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
        val dir = listOf(File("build"), File("app/build")).first { it.exists() }.let { File(it, "dkkb-shots/space") }.apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return b
    }

    private fun lum(p: Int) = (Color.red(p) * 299 + Color.green(p) * 587 + Color.blue(p) * 114) / 1000

    /** chassis x [cx], y [y0]..[y1] की पट्टी में कितने पिक्सेल बदले */
    private fun moved(v: DKTypewriterKeyboardView, a: Bitmap, b: Bitmap, cx: Int, y0: Int, y1: Int, half: Int = 5): Int {
        val sx = v.chassisW / 1240f; val sy = v.chassisH / 719f
        var n = 0
        for (y in y0..y1 step 2) for (dx in -half..half) {
            val px = (v.chassisX + (cx + dx) * sx).toInt(); val py = (v.toolbarH + y * sy).toInt()
            if (kotlin.math.abs(lum(a.getPixel(px, py)) - lum(b.getPixel(px, py))) > 12) n++
        }
        return n
    }

    @Test fun spaceUsesVideoRods3And11() {
        val v = view()
        v.keys.forEach { it.visibility = View.INVISIBLE }
        assertEquals(listOf(3, 11), v.spaceBars())
        val rest = shot(v, "space_rest")
        val sp = v.keys.first { it.key.action == DkAction.SPACE }
        sp.showPressedForShot(true)
        val down = shot(v, "space_down")
        sp.showPressedForShot(false)
        // खांचा (typebar का हुक) + बटनों के बीच वाली लंबी डंडी + bracket - तीनों हिले
        for (x in listOf(398, 743)) assertTrue("typebar $x का हुक", moved(v, rest, down, x, 30, 90) > 8)
        assertTrue("397 की लंबी डंडी", moved(v, rest, down, 397, 345, 410) > 8)
        assertTrue("738 की लंबी डंडी", moved(v, rest, down, 738, 345, 410) > 8)
        // पुरानी जगह (6 / 13) की typebar Space से नहीं
        for (x in listOf(532, 832)) assertTrue("typebar $x Space से नहीं", moved(v, rest, down, x, 30, 90) <= 4)
    }

    @Test fun lettersStillMoveOnlyTheirOwnBar() {
        val v = view()
        v.keys.forEach { it.visibility = View.INVISIBLE }
        val rest = shot(v, "letters_rest")
        for (n in listOf("d", "x", "h", "b", "f")) {
            val k = v.keys.first { it.key.label == n }
            k.showPressedForShot(true)
            val down = shot(v, "letter_$n")
            k.showPressedForShot(false)
            for (x in listOf(398, 743)) assertTrue("$n दबाने पर Space की typebar $x नहीं हिली", moved(v, rest, down, x, 30, 90) <= 4)
            val own = DKTypewriterKeyboardView.BAR_X[v.barFor(k)]
            assertTrue("$n की अपनी typebar", moved(v, rest, down, own, 30, 90) > 8)
        }
        v.keys.forEach { it.visibility = View.VISIBLE }
        shot(v, "with_keys")
    }
}
