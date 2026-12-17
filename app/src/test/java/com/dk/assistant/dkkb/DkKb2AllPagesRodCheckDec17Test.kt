package com.dk.assistant.dkkb

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.dk.assistant.dk2kb.Dk2Prefs
import com.dk.assistant.typewriter.TwLang
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * 17 दिसंबर 2026 (मालिक: "हर एक बटन से चेक कर लेना कि टैप करने पर रॉड आ रहा है या नहीं... चाहे कौन सा भी बटन हो"):
 * हर पन्ना (अक्षर, ⇧, 123, #+=, फ़ोन-पैड, हिंदी) का हर बटन एक-एक करके दबाओ - बटन छिपाकर सिर्फ़ पीछे की धातु देखो:
 * कुछ न कुछ रॉड / कड़ी साफ़ नीचे आए. हिसाब build/dkkb-shots/all-pages/info.tsv में.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class DkKb2AllPagesRodCheckDec17Test {
    private val c get() = ApplicationProvider.getApplicationContext<Application>()

    @Before fun clean() { Dk2Prefs.p(c).edit().clear().commit() }

    private fun shot(v: View): Bitmap {
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b))
        return b
    }

    private fun lay(v: View) {
        val dm = v.resources.displayMetrics
        repeat(2) {
            v.measure(View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(dm.heightPixels, View.MeasureSpec.AT_MOST))
            v.layout(0, 0, v.measuredWidth, v.measuredHeight)
        }
    }

    @Test fun everyKeyOnEveryPageMovesMetal() {
        val dir = listOf(File("build"), File("app/build")).first { it.exists() }.let { File(it, "dkkb-shots/all-pages") }.apply { mkdirs() }
        val info = StringBuilder()
        val weak = ArrayList<String>()
        val pages = listOf(
            Triple("abc", DkPage.LETTERS, TwLang.EN), Triple("hindi", DkPage.LETTERS, TwLang.HI),
            Triple("num", DkPage.NUM, TwLang.EN), Triple("sym", DkPage.SYM2, TwLang.EN), Triple("phone", DkPage.PHONE, TwLang.EN),
        )
        for ((name, page, lang) in pages) {
            val v = DKTypewriterKeyboardView(c, object : DKTypewriterKeyboardView.Listener {})
            v.lang = lang; v.page = page
            lay(v)
            v.keys.forEach { it.visibility = View.INVISIBLE }
            val rest = shot(v)
            for (k in v.keys) {
                k.showPressedForShot(true)
                val down = shot(v)
                k.showPressedForShot(false)
                var moved = 0
                for (y in 0 until rest.height step 2) for (x in 0 until rest.width step 2) {
                    val a = rest.getPixel(x, y); val b = down.getPixel(x, y)
                    if (kotlin.math.abs(Color.red(a) - Color.red(b)) + kotlin.math.abs(Color.green(a) - Color.green(b)) + kotlin.math.abs(Color.blue(a) - Color.blue(b)) > 30) moved++
                }
                val bar = v.barFor(k)
                info.append("$name\t${k.key.label}\t${k.key.action}\tchains=${v.chainsFor(k).size}\tbar=$bar\tmoved=$moved\n")
                if (moved <= 300) weak += "$name:'${k.key.label}'=$moved"
            }
        }
        File(dir, "info.tsv").writeText(info.toString())
        assertTrue("इन बटनों पर धातु नहीं हिली: $weak", weak.isEmpty())
    }
}
