package com.dk.assistant.dkkb

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.dk.assistant.dk2kb.Dk2Prefs
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * 17 दिसंबर 2026 (मालिक: "सब बटन दबने पर कितना नीचे, कौन सा रॉड खिसक रहा है, वो भी दिखना चाहिए"):
 * अक्षर पेज का हर बटन एक-एक करके दबाओ - तस्वीर (build/dkkb-shots/keys) + हिसाब (कितना नीचे, कितनी कड़ियाँ / डंडियाँ / टुकड़े).
 * जाँच: हर बटन (Space भी) कुछ न कुछ धातु पूरी दूरी तक नीचे ले जाता है.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class DkKb2EveryKeyRodShotsDec17Test {
    private val c get() = ApplicationProvider.getApplicationContext<Application>()

    @Before fun clean() { Dk2Prefs.p(c).edit().clear().commit() }

    private fun shot(v: View): Bitmap {
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b))
        return b
    }

    private fun save(b: Bitmap, dir: File, name: String) =
        File(dir, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }

    @Test fun everyKeyMovesItsRods() {
        val v = DKTypewriterKeyboardView(c, object : DKTypewriterKeyboardView.Listener {})
        val dm = v.resources.displayMetrics
        repeat(2) {
            v.measure(View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(dm.heightPixels, View.MeasureSpec.AT_MOST))
            v.layout(0, 0, v.measuredWidth, v.measuredHeight)
        }
        val dir = listOf(File("build"), File("app/build")).first { it.exists() }.let { File(it, "dkkb-shots/keys") }.apply { mkdirs() }
        v.keys.forEach { it.visibility = View.INVISIBLE }
        val rest = shot(v); save(rest, dir, "rest")
        val info = StringBuilder()
        for ((n, k) in v.keys.withIndex()) {
            k.showPressedForShot(true)
            val down = shot(v)
            save(down, dir, "key_$n")
            k.visibility = View.VISIBLE
            val withKey = shot(v); save(withKey, dir, "keyv_$n")
            k.visibility = View.INVISIBLE
            var moved = 0
            for (y in 0 until rest.height step 2) for (x in 0 until rest.width step 2) {
                val a = rest.getPixel(x, y); val b = down.getPixel(x, y)
                if (kotlin.math.abs(Color.red(a) - Color.red(b)) + kotlin.math.abs(Color.green(a) - Color.green(b)) + kotlin.math.abs(Color.blue(a) - Color.blue(b)) > 30) moved++
            }
            val chains = v.chainsFor(k)
            val bars = (if (k.key.action == DkAction.SPACE) emptyList() else listOf(v.barFor(k)) + v.linkedBars(k).map { it.first }).filter { it >= 0 }.distinct()
            val pieces = if (k.key.action == DkAction.SPACE) v.links.pieces.size else v.links.pieces.count { it.chain in chains }
            val sp = if (k.key.action == DkAction.SPACE) v.links.chains.count { it.spaceRod } else chains.size
            info.append("$n\t${k.key.label}\t${k.key.action}\t${k.translationY}\t$sp\t${bars.size}\t$pieces\t$moved\t${(k.cell.artCx).toInt()}\t${(k.cell.cy).toInt()}\n")
            assertTrue("'${k.key.label}' दबाने पर धातु नीचे ($moved)", moved > 300)
            k.showPressedForShot(false)
        }
        File(dir, "info.tsv").writeText(info.toString())
    }
}
