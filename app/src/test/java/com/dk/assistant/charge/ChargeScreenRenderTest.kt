package com.dk.assistant.charge

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.BatteryManager
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
/**
 * 9 दिसंबर 2026 (मालिक: "40% की जगह 4, Charging आधा; फ़ास्ट / धीमी और असली चार्जर वॉट दिखे"):
 * असली ChargeActivity को रेंडर करके जाँचो कि कोई लिखा कटे नहीं, चार्जर के वॉट और रफ़्तार सही दिखें. तस्वीरें build/charge-shots/ में.
 */
class ChargeScreenRenderTest {
    private fun batt(pct: Int, maxUa: Int = 2_000_000, maxUv: Int = 9_000_000) {
        val app = ApplicationProvider.getApplicationContext<Application>()
        @Suppress("DEPRECATION")
        app.sendStickyBroadcast(Intent(Intent.ACTION_BATTERY_CHANGED)
            .putExtra(BatteryManager.EXTRA_LEVEL, pct).putExtra(BatteryManager.EXTRA_SCALE, 100)
            .putExtra(BatteryManager.EXTRA_PLUGGED, 1).putExtra(BatteryManager.EXTRA_STATUS, 2)
            .putExtra(BatteryManager.EXTRA_VOLTAGE, 4350).putExtra(BatteryManager.EXTRA_TEMPERATURE, 312)
            .putExtra(ChargeData.X_MAX_CURRENT, maxUa).putExtra(ChargeData.X_MAX_VOLTAGE, maxUv))
    }

    private fun texts(v: View, out: MutableList<TextView>) {
        if (v is TextView && v.visibility == View.VISIBLE) out.add(v)
        if (v is ViewGroup) for (i in 0 until v.childCount) texts(v.getChildAt(i), out)
    }

    private fun dump(v: View, d: Int = 0, out: StringBuilder) {
        if (v is TextView) out.append(" ".repeat(d)).append("'${v.text}' w=${v.width} need=${v.paint.measureText(v.text.toString()).toInt()}\n")
        else out.append(" ".repeat(d)).append("${v.javaClass.simpleName} w=${v.width} h=${v.height} l=${v.left} t=${v.top} ty=${v.translationY} a=${v.alpha} vis=${v.visibility} z=${v.z}\n")
        if (v is ViewGroup) for (i in 0 until v.childCount) dump(v.getChildAt(i), d + 1, out)
    }

    private fun call(a: Any, n: String) = a.javaClass.getDeclaredMethod(n).apply { isAccessible = true }.invoke(a)

    @Test fun render() {
        batt(5)
        val a = Robolectric.buildActivity(ChargeActivity::class.java, ChargeActivity.intent(ApplicationProvider.getApplicationContext(), null, true)).create().get()
        val root = a.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
        val dm = a.resources.displayMetrics
        // (प्रतिशत, चार्जर µA, µV, उम्मीद: चार्जर लिखा, रफ़्तार)
        val cases = listOf(Triple(40, 2_000_000 to 9_000_000, "18 W"), Triple(30, 1_000_000 to 5_000_000, "5 W"),
            Triple(7, 500_000 to 5_000_000, "2.5 W"), Triple(88, 4_000_000 to 11_000_000, "44 W"), Triple(100, 3_000_000 to 20_000_000, "60 W"))
        for ((p, mx, chText) in cases) {
            batt(p, mx.first, mx.second)
            call(a, "refresh")
            root.measure(View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(dm.heightPixels, View.MeasureSpec.EXACTLY))
            root.layout(0, 0, root.measuredWidth, root.measuredHeight)
            val all = mutableListOf<TextView>(); texts(root, all)
            // कोई भी लिखा कटे नहीं (पहले "40%" को 138px मिलते थे, चाहिए 260px)
            for (t in all) {
                val need = t.paint.measureText(t.text.toString()) + t.totalPaddingLeft + t.totalPaddingRight
                assertTrue("'${t.text}' कटा: w=${t.width} need=$need", t.width + 1 >= need)
            }
            val shown = all.map { it.text.toString() }
            assertTrue(shown.toString(), "$p%" in shown)
            assertTrue(shown.toString(), chText in shown)
            val speed = shown.firstOrNull { it.startsWith("⚡ ") }
            when (p) {
                40 -> assertEquals("⚡ फ़ास्ट चार्जिंग • 18 W", speed)
                30 -> assertEquals("⚡ सामान्य चार्जिंग • 5 W", speed)
                7 -> assertEquals("⚡ धीमी चार्जिंग • 2.5 W", speed)
                88 -> assertEquals("⚡ सुपर फ़ास्ट चार्जिंग • 44 W", speed)
                100 -> assertEquals("पूरा = रफ़्तार नहीं", null, speed)
            }
            val sb = StringBuilder(); dump(root, 0, sb); println("=== $p\n$sb")
            val b = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
            root.draw(Canvas(b))
            File("build/charge-shots").apply { mkdirs() }.let { File(it, "pct_$p.png").outputStream().use { o -> b.compress(Bitmap.CompressFormat.PNG, 100, o) } }
        }
    }
}
