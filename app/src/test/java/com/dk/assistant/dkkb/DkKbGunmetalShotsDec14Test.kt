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
 * 14 दिसंबर 2026 (मालिक: "धातु प्लेट के ऊपर रखी है, जुड़ी नहीं; दबाने पर सिर्फ़ डंडी नीचे, पीछे का सफ़ेद नहीं खिंचे"):
 * बिना बटन / बटन के साथ / दो बटन दबे - तस्वीरें build/dkkb-shots में, और जाँच कि प्लेट नहीं खिसकती.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class DkKbGunmetalShotsDec14Test {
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
        val dir = listOf(File("build"), File("app/build")).first { it.exists() }.let { File(it, "dkkb-shots") }.apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return b
    }

    private fun lum(p: Int) = (Color.red(p) + Color.green(p) + Color.blue(p)) / 3

    private fun shots(dark: Boolean, tag: String) {
        val v = view(); v.darkMode = dark
        v.keys.forEach { it.visibility = View.INVISIBLE }
        val rodsRest = shot(v, "60_gm_${tag}_rods_only")
        val a = v.keys.first { it.key.label == "e" }; val b = v.keys.first { it.key.label == "o" }
        val sp = v.keys.first { it.key.action == DkAction.SPACE }
        listOf(a, b, sp).forEach { it.showPressedForShot(true) }
        val rodsDown = shot(v, "61_gm_${tag}_rods_only_pressed")
        listOf(a, b, sp).forEach { it.showPressedForShot(false) }
        v.keys.forEach { it.visibility = View.VISIBLE }
        shot(v, "62_gm_${tag}_with_keys")
        listOf(a, b, sp).forEach { it.showPressedForShot(true) }
        shot(v, "63_gm_${tag}_with_keys_pressed")
        // प्लेट कभी नहीं खिंचती: दबी डंडियों के खाने और Space-शाफ़्ट के बाहर एक भी पिक्सेल नहीं बदलता
        val sx = v.chassisW / 1240f; val ox = v.chassisX; val sy = v.chassisH / 719f // 30 दिसंबर 2026: chassis block अब Keyboard Size से, बीच में
        // 17 दिसंबर 2026 (मालिक: "स्पेस में ऊपर का खांचा भी नीचे आए"): Space दबा है, तो उससे जुड़ी typebar के खाने भी
        val cols = listOf(a, b).flatMap { k -> listOf(v.barFor(k)) + v.linkedBars(k).map { it.first } }.filter { it >= 0 }.map { DKTypewriterKeyboardView.BAR_X[it] }
        val spaceCols = v.spaceBars().map { DKTypewriterKeyboardView.BAR_X[it] }
        // 17 दिसंबर 2026 (मालिक: "जुड़ी पूरी कड़ी साथ नीचे आए"): दबे बटनों की कड़ियाँ (+ Space से जुड़ी) भी अब चलती हैं -
        // उनके खाने (नीचे खिसकने की दूरी समेत) छोड़कर बाकी प्लेट अब भी एक पिक्सेल नहीं बदले
        val travel = (TypewriterKeyView.PRESS_DP * v.resources.displayMetrics.density / sy).toInt() + 3
        val linked = (listOf(a, b).flatMap { v.chainsFor(it).toList() } + v.spaceChains().toList())
            .map { v.links.chains[it] }
        var moved = 0; var seen = 0
        for (cy in 0 until 719 step 3) for (cx in 0 until 1240 step 3) {
            if (cols.any { kotlin.math.abs(cx - it) <= DKTypewriterKeyboardView.BAR_EDGE + 2 }) continue
            // Space से जुड़ी typebar सिर्फ़ अपने डंडी वाले हिस्से (खांचे से नीचे तक) में खिसकती है
            // 17 दिसंबर 2026: अब सिर्फ़ दो typebar (पहले 15 - पड़ोसी खाने भी उन्हीं में थे), इसलिए दबी बटन वाली typebar
            // जितना ही खाना ([BAR_EDGE]) - खाने के बाहर की जाँच वैसी ही सख़्त
            if (cy <= DKTypewriterKeyboardView.BAR_BOTTOM + travel && spaceCols.any { kotlin.math.abs(cx - it) <= DKTypewriterKeyboardView.BAR_EDGE + 2 }) continue
            if (cx in 360..886 && cy >= DKTypewriterKeyboardView.SPRING_TOP - 2) continue
            if (linked.any { cx in it.l - 2..it.r + 2 && cy in it.t - 2..it.b + travel }) continue
            val x = (ox + cx * sx).toInt().coerceIn(0, v.width - 1); val yy = (v.toolbarH + cy * sy).toInt().coerceIn(0, v.height - 1)
            seen++
            if (kotlin.math.abs(lum(rodsRest.getPixel(x, yy)) - lum(rodsDown.getPixel(x, yy))) > 6) moved++
        }
        // 17 दिसंबर 2026: Space अब अपनी typebar भी खांचे तक नीचे लाता है (मालिक का बदलाव) - वे खाने जाँच से बाहर, इसलिए
        // जाँचे गए पिक्सेल ~53k से ~43k. असली जाँच (प्लेट एक पिक्सेल भी न खिंचे, नीचे) वैसी ही सख़्त.
        assertTrue("जाँच हुई ($seen)", seen > 40_000)
        assertTrue("प्लेट नहीं खिंची ($moved)", moved <= 20)
    }

    @Test fun lightShots() = shots(false, "light")
    @Test fun darkShots() = shots(true, "dark")
}
