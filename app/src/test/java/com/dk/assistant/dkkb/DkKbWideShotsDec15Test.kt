package com.dk.assistant.dkkb

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.dk.assistant.dk2kb.Dk2Prefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** 15 दिसंबर 2026: असली View - फ़ोन लेटा / टैबलेट में रॉड नहीं, नंबर-पैड; फ़ोन खड़ा पहले जैसा. तस्वीरें build/dkkb-shots */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DkKbWideShotsDec15Test {
    private val c get() = ApplicationProvider.getApplicationContext<Application>()

    @Before fun clean() { Dk2Prefs.p(c).edit().clear().commit() }

    private fun view(dark: Boolean = false): DKTypewriterKeyboardView {
        val v = DKTypewriterKeyboardView(c, object : DKTypewriterKeyboardView.Listener {})
        v.darkMode = dark
        val dm = v.resources.displayMetrics
        repeat(2) {
            v.measure(View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(dm.heightPixels, View.MeasureSpec.AT_MOST))
            v.layout(0, 0, v.measuredWidth, v.measuredHeight)
        }
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        repeat(2) {
            v.measure(View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(dm.heightPixels, View.MeasureSpec.AT_MOST))
            v.layout(0, 0, v.measuredWidth, v.measuredHeight)
        }
        return v
    }

    private fun shot(v: View, name: String): Bitmap {
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b))
        val dir = listOf(File("build"), File("app/build")).first { it.exists() }.let { File(it, "dkkb-shots") }.apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return b
    }

    /** बटन छिपाकर: toolbar के नीचे सब एक ही सादा रंग = कोई रॉड / खांचा नहीं */
    private fun plainBehindKeys(v: DKTypewriterKeyboardView, tag: String) {
        v.keys.forEach { it.visibility = View.INVISIBLE }
        val b = shot(v, "70_wide_${tag}_no_keys")
        val ref = b.getPixel(b.width / 2, b.height - 2)
        var off = 0
        for (y in v.toolbarH + 2 until b.height step 2) for (x in 0 until b.width step 2) {
            val p = b.getPixel(x, y)
            if (Math.abs(Color.red(p) - Color.red(ref)) + Math.abs(Color.green(p) - Color.green(ref)) + Math.abs(Color.blue(p) - Color.blue(ref)) > 6) off++
        }
        assertEquals("$tag: बटन के पीछे सिर्फ़ सादा रंग", 0, off)
        v.keys.forEach { it.visibility = View.VISIBLE }
        shot(v, "71_wide_${tag}_keys")
        // दबाने पर भी कोई रॉड नहीं खिंचती
        v.keys.first { it.key.label == "e" }.showPressedForShot(true)
        v.keys.first { it.key.action == DkAction.SPACE }.showPressedForShot(true)
        shot(v, "72_wide_${tag}_pressed")
    }

    private fun padChecks(v: DKTypewriterKeyboardView) {
        assertTrue(v.wide)
        for (d in "0123456789") assertTrue("अंक $d", v.keys.any { it.key.label == d.toString() })
        assertTrue("QWERTY वैसा ही", "qwertyuiopasdfghjklzxcvbnm".all { ch -> v.keys.any { it.key.label == ch.toString() } })
        // नंबर-पैड दाएँ, अक्षर बाएँ
        val p = v.keys.first { it.key.label == "1" }; val l = v.keys.first { it.key.label == "p" }
        assertTrue(p.cell.artLeft > l.cell.artRight)
        // गोल बटन एक-जैसे, पंक्ति-अंतर के अनुपात में
        val ds = v.keys.filter { it.key.art == DkArt.ROUND }.map { it.diameter }.toSet()
        assertTrue(ds.size <= 2)
    }

    @Test @Config(sdk = [34], application = Application::class, qualifiers = "w891dp-h411dp-land-xxhdpi")
    fun phoneLandscape() { val v = view(); padChecks(v); plainBehindKeys(v, "phone_land_light") }

    @Test @Config(sdk = [34], application = Application::class, qualifiers = "w891dp-h411dp-land-xxhdpi")
    fun phoneLandscapeDark() { val v = view(dark = true); padChecks(v); plainBehindKeys(v, "phone_land_dark") }

    @Test @Config(sdk = [34], application = Application::class, qualifiers = "sw800dp-w800dp-h1280dp-port-mdpi")
    fun tabletPortrait() {
        // 15 दिसंबर 2026 (मालिक): टैबलेट सीधा = पहले वाला धातु वाला कीबोर्ड (रॉड वाली फ़ोटो), नंबर-पैड नहीं
        val v = view(dark = true)
        assertFalse("टैबलेट खड़ा = पुराना रूप", v.wide)
        assertFalse("नंबर-पैड नहीं", v.keys.any { it.key.label == "5" })
        shot(v, "74_tab_port_metal")
    }

    @Test @Config(sdk = [34], application = Application::class, qualifiers = "sw800dp-w1280dp-h800dp-land-mdpi")
    fun tabletLandscape() { val v = view(dark = true); padChecks(v); plainBehindKeys(v, "tab_land_dark") }

    @Test @Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
    fun phonePortraitUnchanged() {
        val v = view()
        assertFalse("खड़ा फ़ोन = पुराना रूप", v.wide)
        assertFalse("नंबर-पैड नहीं", v.keys.any { it.key.label == "5" })
        val dm = v.resources.displayMetrics
        assertEquals((minOf(dm.widthPixels * DkKbLayout.fit(DkKbLayout.SIZE_MAX) * DkKbLayout.CHASSIS_ASPECT, dm.heightPixels * 0.42f)).toInt(), v.chassisH)
        shot(v, "73_portrait_same")
    }
}
