package com.dk.assistant.dkkb

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.dk.assistant.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** 12 दिसंबर 2026: DK Photo कीबोर्ड की असली तस्वीर -> build/dkkb-shots (आँख से जाँच) + पारदर्शी PNG जाँच */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class DkKbRenderTest {
    private val c get() = ApplicationProvider.getApplicationContext<Application>()

    private fun view() = DKTypewriterKeyboardView(c, object : DKTypewriterKeyboardView.Listener {})

    private fun layout(v: View) {
        val dm = v.resources.displayMetrics
        v.measure(View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(dm.heightPixels, View.MeasureSpec.AT_MOST))
        v.layout(0, 0, v.measuredWidth, v.measuredHeight)
        // onSizeChanged ने बटन बनाए - उन्हें भी जगह दो
        v.measure(View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(dm.heightPixels, View.MeasureSpec.AT_MOST))
        v.layout(0, 0, v.measuredWidth, v.measuredHeight)
    }

    private fun shot(v: DKTypewriterKeyboardView, name: String): Bitmap {
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b))
        val dir = listOf(File("build"), File("app/build")).first { it.exists() }.let { File(it, "dkkb-shots") }.apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return b
    }

    @Test fun letters() {
        val v = view(); layout(v)
        // 13 दिसंबर 2026 (मालिक: typewriter spec): नीचे की पंक्ति में "." जुड़ा - 4 → 5
        assertEquals(10 + 9 + 9 + 5, v.keys.size)
        val b = shot(v, "01_letters")
        // ऊपर की पट्टी off-white, नीचे #D8D8D8 रेखा
        assertEquals(DKTypewriterKeyboardView.TOOLBAR_BG, b.getPixel(v.width / 4, 4))
        val q = v.keyView("q")!!
        // 29 दिसंबर 2026: वीडियो जैसा मोटा chrome घेरा - नमूना बटन के चेहरे के बीच से (पहले छूने के खाने के बीच से, जो घेरे पर पड़ता था)
        val qb = q.bodyRect()
        val p = b.getPixel(q.left + (qb.centerX() - q.diameter * 0.25f).toInt(), q.top + (qb.centerY() - q.diameter * 0.25f).toInt())
        assertTrue("क्रीम बटन ${Integer.toHexString(p)}", Color.red(p) > 200 && Color.green(p) > 195)
        val del = v.keys.first { it.key.action == DkAction.DELETE }
        val d = b.getPixel(del.left + del.width / 2 - (del.diameter * 0.45f).toInt(), del.top + del.height / 2)
        assertTrue("⌫ लाल ${Integer.toHexString(d)}", Color.red(d) > 2 * Color.green(d))
    }

    @Test fun pressedShiftNumbersSymbols() {
        val v = view(); layout(v)
        v.pressForShot("g"); v.pressForShot(" "); v.pressForShot("del")
        shot(v, "02_pressed")
        v.pressForShot("g", false); v.pressForShot(" ", false); v.pressForShot("del", false)
        v.shift = DKTypewriterKeyboardView.Shift.LOCK
        shot(v, "03_caps")
        v.page = DkPage.NUM; layout(v); v.enterText = "Send"
        shot(v, "04_numbers")
        v.page = DkPage.SYM2; layout(v); shot(v, "05_symbols")
        v.page = DkPage.EMOJI; layout(v); shot(v, "06_emoji")
    }

    @Test fun keyPngsAreTransparent() {
        val ids = listOf(
            R.drawable.key_round_normal, R.drawable.key_round_pressed, R.drawable.key_pill_normal, R.drawable.key_pill_pressed,
            R.drawable.key_red_normal, R.drawable.key_red_pressed, R.drawable.key_space_normal, R.drawable.key_space_pressed,
            R.drawable.ic_top_coil, R.drawable.ic_kb_theme, R.drawable.ic_dk_ai, R.drawable.ic_globe, R.drawable.ic_mic,
            R.drawable.ic_shift, R.drawable.ic_backspace, R.drawable.ic_enter, R.drawable.ic_emoji,
        )
        val o = BitmapFactory.Options().apply { inScaled = false }
        for (id in ids) {
            val b = BitmapFactory.decodeResource(c.resources, id, o)
            val name = c.resources.getResourceEntryName(id)
            assertTrue("$name alpha", b.hasAlpha())
            for ((x, y) in listOf(0 to 0, b.width - 1 to 0, 0 to b.height - 1, b.width - 1 to b.height - 1)) {
                assertTrue("$name कोना ($x,$y) पारदर्शी नहीं - डिब्बा दिखेगा", Color.alpha(b.getPixel(x, y)) < 8)
            }
        }
    }
}
