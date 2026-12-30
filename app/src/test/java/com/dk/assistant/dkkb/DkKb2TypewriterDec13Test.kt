package com.dk.assistant.dkkb

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Looper
import android.view.View
import android.widget.ImageView
import androidx.test.core.app.ApplicationProvider
import com.dk.assistant.dk2kb.Dk2Prefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * 13 दिसंबर 2026 (मालिक: "Vintage Typewriter Keyboard - Phase 1" + "नीचे का माइक और भाषा वाला बटन हटा देना"):
 * नीचे की 🌐 / 🎤 पट्टी नहीं, नीचे की पंक्ति 123 / Emoji / Space / . / Enter, बटन-साइज़ 85-115% सिर्फ़ बटनों पर
 * (chassis वही), दबाने पर 2dp नीचे + डंडी ऊपर, ⌫ लाल.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class DkKb2TypewriterDec13Test {
    private val c get() = ApplicationProvider.getApplicationContext<Application>()

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun view() = DKTypewriterKeyboardView(c, object : DKTypewriterKeyboardView.Listener {})

    private fun layout(v: View) {
        val dm = v.resources.displayMetrics
        repeat(2) {
            v.measure(View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(dm.heightPixels, View.MeasureSpec.AT_MOST))
            v.layout(0, 0, v.measuredWidth, v.measuredHeight)
        }
    }

    private fun shot(v: View, name: String): Bitmap {
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b))
        val dir = listOf(File("build"), File("app/build")).first { it.exists() }.let { File(it, "dkkb-shots") }.apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return b
    }

    @Before fun clean() { Dk2Prefs.p(c).edit().clear().commit() }

    @Test fun noBottomGlobeOrMicBar() {
        val v = view(); layout(v)
        assertEquals(v.toolbarH + v.chassisH, v.measuredHeight)
        // पट्टी के नीचे कोई ImageView (🌐 / 🎤) नहीं - सिर्फ़ बटन
        for (i in 0 until v.childCount) {
            val ch = v.getChildAt(i)
            if (ch is ImageView) assertTrue("ऊपर की पट्टी के बाहर ImageView", ch.bottom <= v.toolbarH)
        }
        assertFalse((0 until v.childCount).any { v.getChildAt(it).contentDescription == c.getString(com.dk.assistant.R.string.dkkb_globe) })
        assertFalse((0 until v.childCount).any { v.getChildAt(it).contentDescription == c.getString(com.dk.assistant.R.string.dkkb_mic) })
        // chassis नीचे के किनारे तक
        val b = shot(v, "20_kb2_no_bottom_bar")
        assertTrue(v.keys.all { it.bottom <= v.height })
        assertEquals(v.height, b.height)
    }

    @Test fun bottomRowHasPeriod() {
        val v = view(); layout(v)
        val row = v.keys.filter { it.cell.row == 3 }
        assertEquals(listOf(DkAction.PAGE_NUM, DkAction.PAGE_EMOJI, DkAction.SPACE, DkAction.CHAR, DkAction.ENTER), row.map { it.key.action })
        assertEquals(".", row[3].key.label)
        assertEquals(DkArt.ROUND, row[3].key.art)
    }

    @Test fun keySizeScalesOnlyKeysNotChassis() {
        val v = view(); layout(v)
        val h0 = v.measuredHeight; val ch0 = v.chassisH; val w0 = v.measuredWidth
        val d0 = v.keys.first { it.key.label == "q" }.diameter
        v.keyPct = 85; layout(v)
        val dSmall = v.keys.first { it.key.label == "q" }.diameter
        shot(v, "21_kb2_keys_85")
        v.keyPct = 115; layout(v)
        val dBig = v.keys.first { it.key.label == "q" }.diameter
        shot(v, "22_kb2_keys_115")
        assertTrue(dSmall < d0 && d0 < dBig)
        assertEquals(0.85f, dSmall / d0, 0.02f)
        // chassis / ऊँचाई / चौड़ाई बिलकुल वही
        assertEquals(h0, v.measuredHeight); assertEquals(ch0, v.chassisH); assertEquals(w0, v.measuredWidth)
        // 115% पर भी कोई बटन अपने खाने से बाहर नहीं, ऊपर-नीचे भी पंक्ति में
        for (k in v.keys) {
            val r = k.bodyRect()
            assertTrue(r.width() <= k.cell.artW + 1f)
            assertTrue(r.height() <= k.cell.h + 1f)
        }
        // सीमा के बाहर का मान 85..115 में
        v.keyPct = 300; assertEquals(DkKbLayout.KEYS_MAX, v.keyPct)
        v.keyPct = 10; assertEquals(DkKbLayout.KEYS_MIN, v.keyPct)
    }

    /**
     * 14 दिसंबर 2026 (मालिक का बदलाव: "6-8dp नीचे; पीछे की डंडी ऊपर नहीं, नीचे आए - सिर्फ़ वायर, खाना वहीं"):
     * पहले यहाँ 2dp और डंडी ऊपर उठना जाँचा जाता था. अब वही test नए नियम से: 7dp, और उसी बटन की typebar उतनी ही नीचे.
     */
    @Test fun pressMovesKey7dpAndRodDown() {
        val v = view(); layout(v)
        assertEquals(7f, TypewriterKeyView.PRESS_DP, 0f)
        val k = v.keys.first { it.key.label == "g" }
        val bar = v.barFor(k)
        assertTrue(bar in DKTypewriterKeyboardView.BAR_X.indices)
        assertEquals(0f, v.barOffset(bar), 0f)
        k.showPressedForShot(true)
        // 29 दिसंबर 2026 (मालिक: वीडियो जैसा सेम टू सेम): बटन व्यास का 12% नीचे; डंडी का हुक वीडियो जितना (खांचे के अंदर)
        val travel = k.pressTravel()
        assertEquals(travel, k.translationY, 0.01f)
        // 17 दिसंबर 2026 (मालिक: "गैप से बाहर नहीं आना चाहिए, जितना पहले आता था उतना ही"): डंडी अपने animator से, पहले जितनी
        assertEquals("डंडी पहले जितनी नीचे", DKTypewriterKeyboardView.ROD_DROP_PX * v.chassisH / 719f, v.barOffset(bar), 0.01f)
        assertEquals("डंडी वीडियो जितनी (चौड़ाई का ~0.9%)", v.chassisW * DKTypewriterKeyboardView.ROD_DROP_PX / 1240f, v.barOffset(bar), 0.5f)
        shot(v, "23_kb2_pressed_rod")
        k.showPressedForShot(false)
        assertEquals(0f, k.translationY, 0f)
        assertEquals(0f, v.barOffset(bar), 0f)
    }

    @Test fun backspaceStaysRed() {
        val v = view(); layout(v)
        val del = v.keys.first { it.key.action == DkAction.DELETE }
        assertEquals(DkArt.RED, del.key.art)
        val b = shot(v, "24_kb2_red_del")
        val p = b.getPixel(del.left + (del.cell.artCx - del.cell.left).toInt() - (del.diameter * 0.3f).toInt(), del.top + del.height / 2)
        assertTrue("⌫ लाल नहीं: ${Integer.toHexString(p)}", Color.red(p) > Color.green(p) + 40 && Color.red(p) > Color.blue(p) + 40)
    }

    @Test fun settingsPanelKeySizeRowSavesAndApplies() {
        val panel = DkSettingsPanel(c, null, object : DkSettingsPanel.Cb {
            override fun close() = Unit
            override fun changed() = Unit
            override fun fullSettings() = Unit
        })
        assertEquals("100%", panel.keysValue.text.toString())
        Dk2Prefs.setInt(c, Dk2Prefs.KEYS, 110); panel.refresh()
        assertEquals("110%", panel.keysValue.text.toString())
        assertEquals(110, Dk2Prefs.keys(c))
        Dk2Prefs.setInt(c, Dk2Prefs.KEYS, 999)
        assertEquals(Dk2Prefs.KEYS_MAX, Dk2Prefs.keys(c))
        idle()
    }
}
