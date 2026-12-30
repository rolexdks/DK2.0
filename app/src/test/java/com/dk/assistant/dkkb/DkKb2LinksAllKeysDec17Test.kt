package com.dk.assistant.dkkb

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.dk.assistant.dk2kb.Dk2Prefs
import com.dk.assistant.typewriter.TwLang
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
 * 17 दिसंबर 2026 (मालिक: "KB2 के बाकी कीबोर्ड बटन पर भी कड़ी का यही असर जोड़ो"):
 * हर पेज (अक्षर / 123 / #+= / इमोजी / फ़ोन, अंग्रेज़ी + हिंदी) का हर बटन किसी कड़ी से जुड़ा, दबाने पर वह कड़ी नीचे.
 * Space = नीचे की छड़ (उसकी कड़ियाँ पहले से).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class DkKb2LinksAllKeysDec17Test {
    private val c get() = ApplicationProvider.getApplicationContext<Application>()

    @Before fun clean() { Dk2Prefs.p(c).edit().clear().commit() }

    private fun lay(v: DKTypewriterKeyboardView) {
        val dm = v.resources.displayMetrics
        repeat(2) {
            v.measure(View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(dm.heightPixels, View.MeasureSpec.AT_MOST))
            v.layout(0, 0, v.measuredWidth, v.measuredHeight)
        }
    }

    private fun view(): DKTypewriterKeyboardView =
        DKTypewriterKeyboardView(c, object : DKTypewriterKeyboardView.Listener {}).also { lay(it) }

    private fun shot(v: View, name: String): Bitmap {
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b))
        val dir = listOf(File("build"), File("app/build")).first { it.exists() }.let { File(it, "dkkb-shots") }.apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return b
    }

    private fun lum(p: Int) = (Color.red(p) + Color.green(p) + Color.blue(p)) / 3

    @Test fun everyKeyOnEveryPageHasAChain() {
        val v = view()
        val hi = TwLang.values().first { !it.latin }
        for (lang in listOf(TwLang.EN, hi)) for (page in DkPage.values()) {
            v.lang = lang; v.page = page; lay(v)
            assertTrue("$lang $page: बटन बने", v.keys.isNotEmpty())
            for (k in v.keys) {
                if (k.key.action == DkAction.SPACE) continue
                assertTrue("$lang $page '${k.key.label}' की कड़ी", v.chainsFor(k).isNotEmpty())
            }
        }
    }

    @Test fun keyWithoutCapTakesNearestChain() {
        val v = view()
        val dot = v.keys.first { it.key.label == "." }
        val i = v.chainsFor(dot).single()
        val ch = v.links.chains[i]
        val p = v.keyChassis(dot)
        val dx = maxOf(0f, ch.l - p[0], p[0] - ch.r); val dy = maxOf(0f, ch.t - p[1], p[1] - ch.b)
        assertTrue("'.' की कड़ी पास ही ($dx, $dy)", dx <= 140f && dy <= 140f)
    }

    private fun moved(a: Bitmap, b: Bitmap, v: DKTypewriterKeyboardView, ch: DkRodLinks.Chain): Int {
        val sx = v.chassisW / 1240f; val ox = v.chassisX; val sy = v.chassisH / 719f // 30 दिसंबर 2026: chassis block अब Keyboard Size से, बीच में
        var n = 0
        for (y in ch.t until ch.b step 2) for (x in ch.l until ch.r step 2) {
            val px = (ox + x * sx).toInt(); val py = (v.toolbarH + y * sy).toInt()
            if (kotlin.math.abs(lum(a.getPixel(px, py)) - lum(b.getPixel(px, py))) > 12) n++
        }
        return n
    }

    private fun pressAndCheck(v: DKTypewriterKeyboardView, k: TypewriterKeyView, rest: Bitmap, name: String) {
        k.showPressedForShot(true)
        val down = shot(v, name)
        for (i in v.chainsFor(k)) assertTrue("$name: कड़ी $i खिसकी", moved(rest, down, v, v.links.chains[i]) > 40)
        k.showPressedForShot(false)
        shot(v, "x")
    }

    @Test fun pressingOtherKeysMovesTheirChain() {
        val v = view()
        v.keys.forEach { it.visibility = View.INVISIBLE }
        val rest = shot(v, "80_all_letters_rest")
        pressAndCheck(v, v.keys.first { it.key.label == "." }, rest, "81_all_dot")
        pressAndCheck(v, v.keys.first { it.key.action == DkAction.DELETE }, rest, "81_all_delete")
        pressAndCheck(v, v.keys.first { it.key.action == DkAction.PAGE_NUM }, rest, "81_all_123")

        v.page = DkPage.NUM; lay(v); v.keys.forEach { it.visibility = View.INVISIBLE }
        val numRest = shot(v, "82_all_num_rest")
        for (l in listOf("5", "#", "?", ",")) pressAndCheck(v, v.keys.first { it.key.label == l }, numRest, "83_all_num_$l")

        v.page = DkPage.PHONE; lay(v); v.keys.forEach { it.visibility = View.INVISIBLE }
        val phRest = shot(v, "84_all_phone_rest")
        pressAndCheck(v, v.keys.first { it.key.label == "0" }, phRest, "85_all_phone_0")

        v.page = DkPage.LETTERS; v.lang = TwLang.values().first { !it.latin }; lay(v); v.keys.forEach { it.visibility = View.INVISIBLE }
        val hiRest = shot(v, "86_all_hi_rest")
        for (l in listOf("ढ", "न")) pressAndCheck(v, v.keys.first { it.key.label == l }, hiRest, "87_all_hi_$l")

        // छोड़ने पर बिल्कुल पहले जैसा
        val again = shot(v, "88_all_hi_rest_again")
        var diff = 0
        for (y in 0 until again.height step 4) for (x in 0 until again.width step 4) if (again.getPixel(x, y) != hiRest.getPixel(x, y)) diff++
        assertEquals(0, diff)
    }

    @Test fun fullKeyboardShots() {
        val v = view()
        v.keys.first { it.key.label == "." }.showPressedForShot(true)
        shot(v, "89_all_keys_dot")
        v.keys.first { it.key.label == "." }.showPressedForShot(false)
        v.page = DkPage.NUM; lay(v)
        shot(v, "90_all_keys_num_rest")
        v.keys.first { it.key.label == "5" }.showPressedForShot(true)
        shot(v, "91_all_keys_num_5")
    }
}
